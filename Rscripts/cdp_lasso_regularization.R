# Lasso regression with a composition as explanatory variable.
#
# Inputs from CoDaPack:
#   X      composition (n x D, positive parts)
#   Y      one real response (menu "X composition, Y real"), or
#   GROUP  a categorical response with two categories (menu "X composition, Y category")
#   V1     method: "L1-clr", "CoDa L1" or "L1-plr"
#   V2     lambda: "1-SE rule", "Minimum CV error" or "Fraction of max"
#   V3     number of cross-validation folds
#   V4     lambda fraction: lambda / lambda max, used with "Fraction of max"
#   V5     add fitted values
#
# All methods fit  eta = b0 + <beta, x>_A = b0 + sum_j b_j clr_j(x),  where
# b = clr(beta) are the clr coefficients (they sum to zero), and differ in the
# compositional norm of beta used as penalty (Saperas-Riera, Mateu-Figueras and
# Martin-Fernandez, 2024, Mathematics 12(9):1388). With beta* = log(beta):
#   L1-clr   sum_j |beta*_j - mean(beta*)| = sum_j |b_j|
#            (zero-sum log-contrast lasso, Lin et al., 2014)
#   CoDa L1  sum_j |beta*_j - median(beta*)|
#   L1-plr   1/(D-1) sum_{i<j} |beta*_i - beta*_j|
#            (Saperas-Riera, Mateu-Figueras and Martin-Fernandez, 2023)
# The loss is the mean squared error / 2 (gaussian) or the mean negative
# log-likelihood (binomial), as in glmnet, so lambda is on the glmnet scale.
#
# CoDa L1 is solved with glmnet on clr(x): clr rows sum to zero, so adding a
# constant m to all coefficients does not change the fit, and the lasso
# penalty sum_j |beta*_j - m| is minimised at m = median(beta*).
# L1-clr and L1-plr are solved exactly with an accelerated proximal gradient
# algorithm (FISTA), whose proximal steps have closed forms.

cdp_check = function(){
  if(!exists('X')) return("No data has been selected")
  if(!exists('Y') & !exists('GROUP')) return("No response has been selected")

  cond1 = cdp_check_compositional(X)
  if(!is.null(cond1)) return(cond1)

  if(exists('GROUP')){
    if(any(is.na(GROUP))) return("The response has missing values")
    k = length(unique(GROUP))
    if(k < 2) return("Response must have at least two categories")
    if(k > 2) return("Only responses with two categories are supported")
  }else{
    if(NCOL(Y) != 1) return("Select only one numeric response variable")
    if(any(is.na(Y))) return("The response has missing values")
  }

  if(!exists('V3') || length(V3) != 1 || is.na(V3) || V3 < 3 || V3 != round(V3))
    return("The number of cross-validation folds must be an integer of at least 3")
  if(V3 > nrow(X)) return("There are fewer observations than cross-validation folds")

  if(V2 == 'Fraction of max'){
    if(!exists('V4') || length(V4) != 1 || is.na(V4) || V4 <= 0 || V4 > 1)
      return("The lambda fraction must be a number greater than 0 and at most 1")
  }
}

#### Penalties and their proximal operators ####
# prox(v, t) = argmin_b 0.5 * ||b - v||^2 + t * penalty(b), for zero-sum v.

# L1-clr: penalty sum|b_j| subject to sum(b) = 0. The solution is
# b_j = S(v_j - mu, t), with S the soft-thresholding and mu the root of the
# piecewise linear, non-increasing function sum_j S(v_j - mu, t), found
# exactly between two of its knots.
cdp_penalty_zero_sum = function(b) sum(abs(b))
cdp_prox_zero_sum = function(v, t){
  knots = sort(c(v - t, v + t))
  d = outer(v, knots, "-")
  f = colSums(pmax(d - t, 0) - pmax(-d - t, 0))
  i = max(which(f >= 0))
  mu = knots[i]
  if(f[i] > 0 && i < length(knots)){
    mu = knots[i] + f[i] * (knots[i + 1] - knots[i]) / (f[i] - f[i + 1])
  }
  w = v - mu
  sign(w) * pmax(abs(w) - t, 0)
}

# L1-plr: penalty 1/(D-1) sum_{i<j} |b_i - b_j| = sum_k w_k b_(k), with b_(k)
# sorted increasingly and w_k = (2k - D - 1)/(D - 1). The proximal point keeps
# the order of v: it is the isotonic (non-decreasing) regression of the sorted
# v_(k) - t * w_k. It also keeps the mean, so b stays zero-sum.
cdp_plr_weights = function(D) (2 * seq_len(D) - D - 1) / (D - 1)
cdp_penalty_plr = function(b) sum(cdp_plr_weights(length(b)) * sort(b))
cdp_prox_plr = function(v, t){
  o = order(v)
  u = v[o] - t * cdp_plr_weights(length(v))
  b = numeric(length(v))
  b[o] = stats::isoreg(seq_along(u), u)$yf
  b
}

# Smallest lambda for which all coefficients are zero, given the gradient g
# of the loss at b = 0 (sum(g) = 0).
cdp_lambda_max = function(g, method){
  if(method == 'L1-clr') return((max(g) - min(g)) / 2)
  # L1-plr: -g / lambda must be a subgradient at 0, i.e. a flow on the
  # complete graph with capacities 1/(D-1): the sum of the k largest
  # entries of -g is at most lambda * k (D - k) / (D - 1) for every k.
  D = length(g)
  k = seq_len(D - 1)
  max(cumsum(sort(-g, decreasing = TRUE))[k] * (D - 1) / (k * (D - k)))
}

cdp_mean_loss = function(y, eta, family){
  if(family == 'gaussian') return(mean((y - eta)^2) / 2)
  mean(log1p(exp(-abs(eta))) + pmax(eta, 0) - y * eta)
}

#### FISTA solver for one lambda, warm-started at (a, b) ####
cdp_fit_prox = function(Z, y, family, lambda, a, b, L, prox, penalty,
                        maxit = 20000, tol = 1e-7){
  n = nrow(Z)
  step = 1 / L
  objective = function(a, b) cdp_mean_loss(y, a + drop(Z %*% b), family) + lambda * penalty(b)
  a_old = a; b_old = b; a_y = a; b_y = b; s = 1
  obj_old = objective(a, b)
  for(it in 1:maxit){
    eta = a_y + drop(Z %*% b_y)
    mu = if(family == 'gaussian') eta else plogis(eta)
    r = mu - y
    a_new = a_y - step * mean(r)
    b_new = prox(b_y - step * drop(crossprod(Z, r)) / n, step * lambda)
    obj_new = objective(a_new, b_new)
    if(obj_new > obj_old){
      # Restart the momentum when the objective increases
      s = 1; a_y = a_old; b_y = b_old
      next
    }
    s_new = (1 + sqrt(1 + 4 * s^2)) / 2
    a_y = a_new + (s - 1) / s_new * (a_new - a_old)
    b_y = b_new + (s - 1) / s_new * (b_new - b_old)
    change = max(abs(c(a_new - a_old, b_new - b_old)))
    a_old = a_new; b_old = b_new; s = s_new
    obj_old = obj_new
    if(change <= tol * max(1, max(abs(b_new)))) return(list(a = a_new, b = b_new, converged = TRUE))
  }
  list(a = a_old, b = b_old, converged = FALSE)
}

cdp_null_model = function(y, family){
  a0 = if(family == 'gaussian') mean(y) else qlogis(mean(y))
  list(a0 = a0, mu0 = if(family == 'gaussian') mean(y) else mean(y))
}

cdp_lambda_path = function(Z, y, family, method, nlambda = 50){
  n = nrow(Z)
  g = drop(crossprod(Z, cdp_null_model(y, family)$mu0 - y)) / n
  ratio = if(n > ncol(Z)) 1e-3 else 1e-2
  cdp_lambda_max(g, method) * exp(seq(0, log(ratio), length.out = nlambda))
}

# Z: centred clr coordinates (rows and columns sum to zero).
cdp_path_prox = function(Z, y, family, lambda, method){
  prox = if(method == 'L1-clr') cdp_prox_zero_sum else cdp_prox_plr
  penalty = if(method == 'L1-clr') cdp_penalty_zero_sum else cdp_penalty_plr
  # Lipschitz constant of the gradient of the loss
  L = svd(cbind(1, Z), nu = 0, nv = 0)$d[1]^2 / nrow(Z)
  if(family == 'binomial') L = L / 4
  a = cdp_null_model(y, family)$a0
  b = rep(0, ncol(Z))
  A = numeric(length(lambda))
  B = matrix(0, ncol(Z), length(lambda), dimnames = list(colnames(Z), NULL))
  converged = logical(length(lambda))
  for(k in seq_along(lambda)){
    fit = cdp_fit_prox(Z, y, family, lambda[k], a, b, L, prox, penalty)
    a = A[k] = fit$a
    b = B[,k] = fit$b
    converged[k] = fit$converged
  }
  list(a0 = A, beta = B, lambda = lambda, converged = converged)
}

cdp_cv_prox = function(Z, y, family, lambda, method, foldid){
  K = max(foldid)
  errors = sapply(1:K, function(k){
    train = foldid != k
    fit = cdp_path_prox(Z[train,,drop = FALSE], y[train], family, lambda, method)
    eta = sweep(Z[!train,,drop = FALSE] %*% fit$beta, 2, fit$a0, "+")
    # Mean squared error (gaussian) or binomial deviance per observation
    apply(eta, 2, function(e) 2 * cdp_mean_loss(y[!train], e, family))
  })
  list(cvm = rowMeans(errors), cvsd = apply(errors, 1, sd) / sqrt(K))
}

# Groups of parts whose coefficients are equal (up to tol), as text lines.
cdp_equal_groups = function(b, parts, tol = 1e-8){
  o = order(b)
  scale = max(1, abs(b))
  group = cumsum(c(TRUE, diff(b[o]) > tol * scale))
  sapply(split(o, group), function(i){
    sprintf("  %10.6f: %s", mean(b[i]), paste(parts[i], collapse = ', '))
  })
}

cdp_analysis = function(){
  method = V1
  lambda_rule = V2
  if(!lambda_rule %in% c('1-SE rule', 'Minimum CV error', 'Fraction of max'))
    stop(sprintf("Unknown lambda rule '%s'", lambda_rule))
  fraction = if(lambda_rule == 'Fraction of max') V4 else NA
  nfolds = V3
  parts = colnames(X)
  n = nrow(X)
  D = ncol(X)

  if(exists('GROUP')){
    family = 'binomial'
    categories = unique(GROUP)
    y = as.numeric(GROUP == categories[2])
    response_text = sprintf("Response: probability of '%s' (reference '%s'), binomial family",
                            categories[2], categories[1])
    fitted_name = sprintf("%s.p", categories[2])
    error_name = 'Binomial deviance'
  }else{
    family = 'gaussian'
    y = as.numeric(Y)
    response_text = sprintf("Response: %s, gaussian family", colnames(Y)[1])
    fitted_name = sprintf("%s.fitted", colnames(Y)[1])
    error_name = 'Mean squared error'
  }

  set.seed(1234567)
  foldid = sample(rep(1:nfolds, length.out = n))

  CLR = coda.base::coordinates(X, 'clr')
  colnames(CLR) = parts

  if(method == 'CoDa L1'){
    method_text = "Method: CoDa L1, penalty on the deviations of the log-coefficients from their median"
    lambda_grid = NULL
    if(!is.na(fraction)){
      # The first lambda of the glmnet path is lambda max; add the fixed lambda
      # to the path so that it also gets a cross-validation error
      lambda_grid = glmnet::glmnet(CLR, y, family = family, standardize = FALSE)$lambda
      lambda_grid = sort(unique(c(lambda_grid, fraction * lambda_grid[1])), decreasing = TRUE)
    }
    cvfit = glmnet::cv.glmnet(CLR, y, family = family, foldid = foldid, standardize = FALSE,
                              lambda = lambda_grid,
                              type.measure = if(family == 'gaussian') 'mse' else 'deviance')
    lambda = cvfit$lambda
    cvm = cvfit$cvm; cvsd = cvfit$cvsd
    # glmnet coefficients are beta* - median(beta*); clr representative:
    GAMMA = as.matrix(cvfit$glmnet.fit$beta)
    BETA = sweep(GAMMA, 2, colMeans(GAMMA))
    A0 = cvfit$glmnet.fit$a0
    n_not_converged = 0
  }else{
    method_text = if(method == 'L1-clr'){
      "Method: L1-clr, zero-sum log-contrast lasso (penalty on the clr coefficients)"
    }else{
      "Method: L1-plr, penalty on all pairwise log-ratios of the coefficients"
    }
    centers = colMeans(CLR)
    Z = sweep(CLR, 2, centers)
    lambda = cdp_lambda_path(Z, y, family, method)
    if(!is.na(fraction)){
      # lambda[1] is lambda max; add the fixed lambda to the path
      lambda = sort(unique(c(lambda, fraction * lambda[1])), decreasing = TRUE)
    }
    fit = cdp_path_prox(Z, y, family, lambda, method)
    cv = cdp_cv_prox(Z, y, family, lambda, method, foldid)
    cvm = cv$cvm; cvsd = cv$cvsd
    BETA = fit$beta
    # Intercept for the uncentred clr coordinates
    A0 = fit$a0 - drop(centers %*% BETA)
    n_not_converged = sum(!fit$converged)
  }
  rownames(BETA) = parts

  i_min = which.min(cvm)
  i_1se = min(which(cvm <= cvm[i_min] + cvsd[i_min]))
  lambda_max = lambda[1]
  if(!is.na(fraction)){
    i_sel = which.min(abs(lambda - fraction * lambda_max))
    selected_text = sprintf("Selected lambda: %.6g (fraction %.6g of lambda max, %s %.6g)",
                            lambda[i_sel], fraction, error_name, cvm[i_sel])
  }else{
    i_sel = if(lambda_rule == '1-SE rule') i_1se else i_min
    selected_text = sprintf("Selected lambda: %.6g (%s)", lambda[i_sel],
                            if(lambda_rule == '1-SE rule') "1-SE rule" else "minimum CV error")
  }
  beta = BETA[, i_sel]
  a0 = A0[i_sel]

  eta = a0 + drop(CLR %*% beta)
  fitted_values = if(family == 'gaussian') eta else plogis(eta)

  coefficients = data.frame(term = c('(Intercept)', parts),
                            clr.coefficient = c(a0, beta))
  coef_table = data.frame(Term = c('(Intercept)', parts),
                          'clr coefficient' = sprintf("%.6f", c(a0, beta)),
                          check.names = FALSE)

  text_output = c(
    "LASSO REGRESSION WITH A COMPOSITIONAL EXPLANATORY VARIABLE",
    method_text,
    response_text,
    sprintf("Observations: %d, parts: %d, cross-validation folds: %d", n, D, nfolds),
    "",
    sprintf("lambda max (all coefficients zero): %.6g", lambda_max),
    sprintf("lambda with minimum CV error: %.6g (%s %.6g)", lambda[i_min], error_name, cvm[i_min]),
    sprintf("lambda with the 1-SE rule:    %.6g (%s %.6g)", lambda[i_1se], error_name, cvm[i_1se]),
    selected_text,
    "",
    "Coefficients at the selected lambda (clr coefficients, they sum to zero):",
    capture.output(print(coef_table, row.names = FALSE, right = FALSE)),
    "")

  if(method == 'L1-clr'){
    selected = parts[abs(beta) > 1e-10]
    text_output = c(text_output,
      sprintf("Selected parts (non-zero coefficient): %s",
              if(length(selected) > 0) paste(selected, collapse = ', ') else "none"))
  }
  if(method == 'CoDa L1'){
    gamma = GAMMA[, i_sel]
    at_median = parts[abs(gamma) <= 1e-10]
    off_median = parts[abs(gamma) > 1e-10]
    text_output = c(text_output,
      sprintf("Parts with coefficient equal to the median (%.6f): %s", -mean(gamma),
              if(length(at_median) > 0) paste(at_median, collapse = ', ') else "none"),
      sprintf("Parts with coefficient different from the median: %s",
              if(length(off_median) > 0) paste(off_median, collapse = ', ') else "none"))
  }
  if(method == 'L1-plr'){
    groups = cdp_equal_groups(beta, parts)
    text_output = c(text_output,
      sprintf("Groups of parts with equal coefficient (%d groups):", length(groups)),
      groups)
  }
  if(n_not_converged > 0){
    text_output = c(text_output, "",
                    sprintf("Warning: the fit did not converge for %d of %d lambda values.",
                            n_not_converged, length(lambda)))
  }

  graphname <- sprintf("%s.svg", tempfile())
  svg(graphname, width = PLOT_WIDTH, height = PLOT_HEIGTH)
  oldpar <- par(mfrow = c(1, 2), mar = c(4.5, 4.5, 2, 1))
  loglambda = log(lambda)
  # Empty frame first, so that the reference lines are drawn under the paths
  matplot(loglambda, t(BETA), type = 'n',
          xlab = 'log(lambda)', ylab = 'clr coefficient',
          main = sprintf('Coefficient path (%s)', method))
  abline(h = 0, col = 'grey')
  median_col = adjustcolor('black', alpha.f = 0.3)
  if(method == 'CoDa L1'){
    # For each lambda, the clr value of the parts tied at the median: glmnet
    # coefficients are beta* - median, so the median is where they are zero.
    # With D even any value between the two central coefficients is a median;
    # this is the one the fit uses.
    lines(loglambda, -colMeans(GAMMA), lwd = 7, col = median_col)
  }
  matlines(loglambda, t(BETA), lty = 1, lwd = 1.2, col = seq_len(D))
  abline(v = loglambda[i_sel], lty = 2)
  # One legend at the top right: the parts (when there are few) and the median
  legend_text = if(D <= 12) parts else character(0)
  legend_col = if(D <= 12) seq_len(D) else character(0)
  legend_lwd = rep(1, length(legend_text))
  if(method == 'CoDa L1'){
    legend_text = c(legend_text, 'median')
    legend_col = c(legend_col, median_col)
    legend_lwd = c(legend_lwd, 7)
  }
  if(length(legend_text) > 0){
    legend('topright', legend = legend_text, col = legend_col, lty = 1, lwd = legend_lwd,
           cex = 0.7, bty = 'n')
  }
  plot(loglambda, cvm, pch = 20, col = 'red', ylim = range(c(cvm - cvsd, cvm + cvsd)),
       xlab = 'log(lambda)', ylab = error_name, main = 'Cross-validation')
  arrows(loglambda, cvm - cvsd, loglambda, cvm + cvsd, length = 0.02, angle = 90, code = 3, col = 'grey50')
  abline(v = loglambda[c(i_min, i_1se)], lty = c(2, 3))
  if(!is.na(fraction)) abline(v = loglambda[i_sel], col = 'blue')
  par(oldpar)
  dev.off()

  new_data = list()
  if(V5){
    new_data = data.frame(fitted_values)
    names(new_data) = fitted_name
  }

  list(
    'text' = text_output,
    'dataframe' = list('lasso_coefficients' = coefficients),
    'graph' = graphname,
    'new_data' = new_data
  )
}

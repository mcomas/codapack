# Lasso regression with a composition as explanatory variable.
#
# Inputs from CoDaPack:
#   X      composition (n x D, positive parts)
#   Y      one real response (menu "X composition, Y real"), or
#   GROUP  a categorical response with two categories (menu "X composition, Y category")
#   V1     method: "Log-contrast (zero-sum)" or "CLR"
#   V2     lambda: "1-SE rule" or "Minimum CV error"
#   V3     number of cross-validation folds
#   V4     add fitted values
#
# Log-contrast lasso (Lin, Shi, Feng and Li, 2014, Biometrika 101(4)):
#   min_{a, b}  loss(y, a + log(X) b) + lambda * sum(|b|)   subject to   sum(b) = 0,
# solved exactly by accelerated proximal gradient (FISTA). With the zero-sum
# constraint the model is a log-contrast: it does not depend on the closure of
# X, and the parts with non-zero coefficient are the selected ones.
#
# CLR lasso: ordinary lasso (glmnet) on the clr coordinates of X.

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
}

# argmin_b 0.5 * ||b - v||^2 + lambda * ||b||_1  subject to  sum(b) = 0.
# The solution is b_j = S(v_j - mu, lambda), where S is soft-thresholding and
# mu solves sum_j S(v_j - mu, lambda) = 0, a piecewise linear, non-increasing
# function of mu; mu is found exactly between two of its knots.
cdp_zero_sum_prox = function(v, lambda){
  knots = sort(c(v - lambda, v + lambda))
  d = outer(v, knots, "-")
  f = colSums(pmax(d - lambda, 0) - pmax(-d - lambda, 0))
  i = max(which(f >= 0))
  mu = knots[i]
  if(f[i] > 0 && i < length(knots)){
    mu = knots[i] + f[i] * (knots[i + 1] - knots[i]) / (f[i] - f[i + 1])
  }
  w = v - mu
  sign(w) * pmax(abs(w) - lambda, 0)
}

cdp_mean_loss = function(y, eta, family){
  if(family == 'gaussian') return(mean((y - eta)^2) / 2)
  mean(log1p(exp(-abs(eta))) + pmax(eta, 0) - y * eta)
}

# Log-contrast lasso for one lambda, warm-started at (a, b).
cdp_fit_zero_sum = function(Z, y, family, lambda, a, b, L, maxit = 20000, tol = 1e-7){
  n = nrow(Z)
  step = 1 / L
  objective = function(a, b) cdp_mean_loss(y, a + drop(Z %*% b), family) + lambda * sum(abs(b))
  a_old = a; b_old = b; a_y = a; b_y = b; s = 1
  obj_old = objective(a, b)
  for(it in 1:maxit){
    eta = a_y + drop(Z %*% b_y)
    mu = if(family == 'gaussian') eta else plogis(eta)
    r = mu - y
    a_new = a_y - step * mean(r)
    b_new = cdp_zero_sum_prox(b_y - step * drop(crossprod(Z, r)) / n, step * lambda)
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
    converged = change <= tol * max(1, max(abs(b_new)))
    obj_old = obj_new
    if(converged) return(list(a = a_new, b = b_new, converged = TRUE))
  }
  list(a = a_old, b = b_old, converged = FALSE)
}

cdp_lambda_path = function(Z, y, family, nlambda = 50){
  n = nrow(Z)
  a0 = if(family == 'gaussian') mean(y) else qlogis(mean(y))
  mu0 = if(family == 'gaussian') rep(a0, n) else rep(mean(y), n)
  g = drop(crossprod(Z, mu0 - y)) / n
  # Smallest lambda with all coefficients zero: |g_j + mu| <= lambda for some mu
  lambda_max = (max(g) - min(g)) / 2
  ratio = if(n > ncol(Z)) 1e-3 else 1e-2
  lambda_max * exp(seq(0, log(ratio), length.out = nlambda))
}

cdp_path_zero_sum = function(Z, y, family, lambda){
  # Lipschitz constant of the gradient on the zero-sum subspace, where the
  # coefficients live: Z b = (Z - rowMeans(Z)) b when sum(b) = 0. It does not
  # depend on the closure of X, so neither does the fit.
  L = svd(cbind(1, Z - rowMeans(Z)), nu = 0, nv = 0)$d[1]^2 / nrow(Z)
  if(family == 'binomial') L = L / 4
  a = if(family == 'gaussian') mean(y) else qlogis(mean(y))
  b = rep(0, ncol(Z))
  A = numeric(length(lambda))
  B = matrix(0, ncol(Z), length(lambda), dimnames = list(colnames(Z), NULL))
  converged = logical(length(lambda))
  for(k in seq_along(lambda)){
    fit = cdp_fit_zero_sum(Z, y, family, lambda[k], a, b, L)
    a = A[k] = fit$a
    b = B[,k] = fit$b
    converged[k] = fit$converged
  }
  list(a0 = A, beta = B, lambda = lambda, converged = converged)
}

cdp_cv_zero_sum = function(Z, y, family, lambda, foldid){
  K = max(foldid)
  errors = sapply(1:K, function(k){
    train = foldid != k
    fit = cdp_path_zero_sum(Z[train,,drop = FALSE], y[train], family, lambda)
    eta = sweep(Z[!train,,drop = FALSE] %*% fit$beta, 2, fit$a0, "+")
    # Mean squared error (gaussian) or binomial deviance per observation
    apply(eta, 2, function(e) 2 * cdp_mean_loss(y[!train], e, family))
  })
  list(cvm = rowMeans(errors), cvsd = apply(errors, 1, sd) / sqrt(K))
}

cdp_analysis = function(){
  method_zero_sum = V1 == 'Log-contrast (zero-sum)'
  use_1se = V2 == '1-SE rule'
  nfolds = V3
  parts = colnames(X)
  n = nrow(X)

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

  if(method_zero_sum){
    method_text = "Method: log-contrast lasso with zero-sum constraint (Lin et al., 2014)"
    lX = log(X)
    centers = colMeans(lX)
    Z = sweep(lX, 2, centers)
    colnames(Z) = parts
    lambda = cdp_lambda_path(Z, y, family)
    fit = cdp_path_zero_sum(Z, y, family, lambda)
    cv = cdp_cv_zero_sum(Z, y, family, lambda, foldid)
    cvm = cv$cvm; cvsd = cv$cvsd
    BETA = fit$beta
    # Intercept on the scale of log(X)
    A0 = fit$a0 - drop(centers %*% BETA)
    n_not_converged = sum(!fit$converged)
    coef_label = 'Log-contrast coefficient'
  }else{
    method_text = "Method: lasso on clr coordinates (glmnet)"
    Z = coda.base::coordinates(X, 'clr')
    colnames(Z) = parts
    cvfit = glmnet::cv.glmnet(Z, y, family = family, foldid = foldid, standardize = FALSE,
                              type.measure = if(family == 'gaussian') 'mse' else 'deviance')
    lambda = cvfit$lambda
    cvm = cvfit$cvm; cvsd = cvfit$cvsd
    BETA = as.matrix(cvfit$glmnet.fit$beta)
    A0 = cvfit$glmnet.fit$a0
    n_not_converged = 0
    coef_label = 'clr coefficient'
  }

  i_min = which.min(cvm)
  i_1se = min(which(cvm <= cvm[i_min] + cvsd[i_min]))
  i_sel = if(use_1se) i_1se else i_min
  beta = BETA[, i_sel]
  a0 = A0[i_sel]
  selected = parts[abs(beta) > 1e-10]

  eta = a0 + drop(if(method_zero_sum) log(X) %*% beta else Z %*% beta)
  fitted_values = if(family == 'gaussian') eta else plogis(eta)

  coefficients = data.frame(term = c('(Intercept)', parts),
                            coefficient = c(a0, beta))
  coef_table = data.frame(Term = c('(Intercept)', parts),
                          Coefficient = sprintf("%.6f", c(a0, beta)))
  names(coef_table)[2] = coef_label

  text_output = c(
    "LASSO REGRESSION WITH A COMPOSITIONAL EXPLANATORY VARIABLE",
    method_text,
    response_text,
    sprintf("Observations: %d, parts: %d, cross-validation folds: %d", n, ncol(X), nfolds),
    "",
    sprintf("lambda with minimum CV error: %.6g (%s %.6g)", lambda[i_min], error_name, cvm[i_min]),
    sprintf("lambda with the 1-SE rule:    %.6g (%s %.6g)", lambda[i_1se], error_name, cvm[i_1se]),
    sprintf("Selected lambda: %.6g (%s)", lambda[i_sel], if(use_1se) "1-SE rule" else "minimum CV error"),
    "",
    sprintf("Coefficients at the selected lambda:"),
    capture.output(print(coef_table, row.names = FALSE, right = FALSE)),
    "",
    sprintf("Selected parts (non-zero coefficient): %s",
            if(length(selected) > 0) paste(selected, collapse = ', ') else "none"))
  if(method_zero_sum){
    text_output = c(text_output,
                    sprintf("Sum of the coefficients of the parts: %.2g", sum(beta)))
  }else{
    text_output = c(text_output,
                    "Coefficients refer to clr coordinates; they are not a sparse log-contrast.")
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
  matplot(loglambda, t(BETA), type = 'l', lty = 1, lwd = 1.2,
          col = seq_len(nrow(BETA)), xlab = 'log(lambda)', ylab = coef_label,
          main = 'Coefficient path')
  abline(v = loglambda[i_sel], lty = 2)
  abline(h = 0, col = 'grey')
  if(nrow(BETA) <= 12){
    legend('topright', legend = parts, col = seq_len(nrow(BETA)), lty = 1, cex = 0.7, bty = 'n')
  }
  plot(loglambda, cvm, pch = 20, col = 'red', ylim = range(c(cvm - cvsd, cvm + cvsd)),
       xlab = 'log(lambda)', ylab = error_name, main = 'Cross-validation')
  arrows(loglambda, cvm - cvsd, loglambda, cvm + cvsd, length = 0.02, angle = 90, code = 3, col = 'grey50')
  abline(v = loglambda[c(i_min, i_1se)], lty = c(2, 3))
  par(oldpar)
  dev.off()

  new_data = list()
  if(V4){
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

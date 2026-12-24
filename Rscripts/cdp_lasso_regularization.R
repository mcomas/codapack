# Lasso regression with a composition as explanatory variable.
#
# Inputs from CoDaPack:
#   X      composition (n x D, positive parts)
#   Y      one real response (menu "X composition, Y real"), or
#   GROUP  a categorical response with two or more categories
#   V1     method: "L1-clr", "L1-coda" or "L1-plr"
#   V2     lambda: "1-SE rule" or "Minimum CV error"
#   V3     number of cross-validation folds
#   V4     add fitted values
#
# All methods fit  eta = b0 + <beta, x>_A = b0 + sum_j b_j clr_j(x),  where
# b = clr(beta) are the clr coefficients (they sum to zero), and differ in the
# compositional norm of beta used as penalty (Saperas-Riera, Mateu-Figueras and
# Martin-Fernandez, 2024, Mathematics 12(9):1388). With beta* = log(beta):
#   L1-clr   sum_j |beta*_j - mean(beta*)| = sum_j |b_j|
#            (zero-sum log-contrast lasso, Lin et al., 2014)
#   L1-coda  sum_j |beta*_j - median(beta*)|
#   L1-plr   1/(D-1) sum_{i<j} |beta*_i - beta*_j|
#            (Saperas-Riera, Mateu-Figueras and Martin-Fernandez, 2023)
# The loss is the mean squared error / 2 (gaussian) or the mean negative
# log-likelihood (binomial or multinomial), as in glmnet.
# Multinomial models use one clr coefficient vector per category and sum
# the selected penalty over categories; the intercepts are not penalized.
#
# L1-coda is solved with glmnet on clr(x): clr rows sum to zero, so adding a
# constant m to all coefficients does not change the fit, and the lasso
# penalty sum_j |beta*_j - m| is minimised at m = median(beta*).
# L1-clr and L1-plr are solved exactly with an accelerated proximal gradient
# algorithm (FISTA), whose proximal steps have closed forms.

cdp_check = function(){
  if(!exists('X')) return("No data has been selected")
  if(!exists('Y') & !exists('GROUP')) return("No response has been selected")

  cond1 = cdp_check_compositional(X)
  if(!is.null(cond1)) return(cond1)
  if(any(!is.finite(X))) return("The composition has non-finite values")

  if(exists('GROUP')){
    if(length(GROUP) != nrow(X)) return("The response and composition have different numbers of observations")
    if(any(is.na(GROUP))) return("The response has missing values")
    k = length(unique(GROUP))
    if(k < 2) return("Response must have at least two categories")
    if(min(table(as.character(GROUP))) < 3)
      return("Each response category needs at least three observations for stratified cross-validation")
  }else{
    if(NCOL(Y) != 1) return("Select only one numeric response variable")
    if(NROW(Y) != nrow(X)) return("The response and composition have different numbers of observations")
    if(any(!is.finite(Y))) return("The response has missing or non-finite values")
  }

  if(!exists('V3') || length(V3) != 1 || !is.numeric(V3) || !is.finite(V3) || V3 < 3 || V3 != round(V3))
    return("The number of cross-validation folds must be an integer of at least 3")
  if(!exists('GROUP') && V3 > nrow(X)) return("There are fewer observations than cross-validation folds")
}

# Assign folds within each category. Every training set retains all categories.
cdp_stratified_folds = function(group, requested){
  categories = unique(as.character(group))
  count = min(table(as.character(group)))
  if(count < 3) stop("Each response category needs at least three observations")
  folds = min(requested, count)
  foldid = integer(length(group))
  for(category in categories){
    rows = which(as.character(group) == category)
    foldid[rows[sample.int(length(rows))]] = rep(seq_len(folds), length.out = length(rows))
  }
  foldid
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

#### Joint multinomial models ####

cdp_softmax = function(eta){
  eta = as.matrix(eta)
  shifted = eta - apply(eta, 1, max)
  probabilities = exp(shifted)
  probabilities / rowSums(probabilities)
}

cdp_multinomial_loss = function(y, eta){
  shifted = eta - apply(eta, 1, max)
  log(rowSums(exp(shifted))) - rowSums(y * shifted)
}

cdp_penalty_coda = function(b) sum(abs(b - median(b)))

# Translation-invariant median L1 penalty. The optimal centre solves the
# Huber location equation sum(clip(v - centre, -t, t)) = 0.
cdp_prox_coda = function(v, t){
  if(t <= 0 || diff(range(v)) == 0) return(v)
  centre = stats::uniroot(function(m) sum(pmax(-t, pmin(t, v - m))),
                           range(v), tol = 1e-14 * max(1, max(abs(v))))$root
  b = centre + sign(v - centre) * pmax(abs(v - centre) - t, 0)
  b + mean(v) - mean(b)
}

cdp_multinomial_penalty = function(method){
  switch(method, 'L1-clr' = cdp_penalty_zero_sum,
         'L1-coda' = cdp_penalty_coda, 'L1-plr' = cdp_penalty_plr)
}

cdp_multinomial_prox = function(method){
  switch(method, 'L1-clr' = cdp_prox_zero_sum,
         'L1-coda' = cdp_prox_coda, 'L1-plr' = cdp_prox_plr)
}

cdp_fit_multinomial = function(Z, y, lambda, a, b, L, method,
                               maxit = 20000, tol = 1e-7){
  n = nrow(Z)
  prox = cdp_multinomial_prox(method)
  penalty = cdp_multinomial_penalty(method)
  objective = function(a, b){
    mean(cdp_multinomial_loss(y, sweep(Z %*% b, 2, a, '+'))) +
      lambda * sum(apply(b, 2, penalty))
  }
  old_a = a; old_b = b; extrap_a = a; extrap_b = b; momentum = 1
  old_objective = objective(a, b)
  for(iteration in seq_len(maxit)){
    residual = cdp_softmax(sweep(Z %*% extrap_b, 2, extrap_a, '+')) - y
    next_a = extrap_a - colMeans(residual) / L
    next_a = next_a - mean(next_a)
    candidate = extrap_b - crossprod(Z, residual) / (n * L)
    candidate = sweep(candidate, 2, colMeans(candidate))
    next_b = vapply(seq_len(ncol(y)), function(k) prox(candidate[,k], lambda / L), numeric(ncol(Z)))
    value = objective(next_a, next_b)
    if(value > old_objective + 1e-12 * max(1, abs(old_objective))){
      momentum = 1; extrap_a = old_a; extrap_b = old_b
      next
    }
    change = max(abs(c(next_a - old_a, next_b - old_b)))
    # A small parameter step alone is insufficient when the design has a
    # large Lipschitz constant: also check the proximal gradient mapping.
    stationarity = L * max(abs(c(next_a - extrap_a, next_b - extrap_b)))
    next_momentum = (1 + sqrt(1 + 4 * momentum^2)) / 2
    extrap_a = next_a + (momentum - 1) / next_momentum * (next_a - old_a)
    extrap_b = next_b + (momentum - 1) / next_momentum * (next_b - old_b)
    old_a = next_a; old_b = next_b; momentum = next_momentum; old_objective = value
    if(max(change, stationarity) <= tol * max(1, max(abs(c(next_a, next_b)))))
      return(list(a = next_a, beta = next_b, converged = TRUE))
  }
  list(a = old_a, beta = old_b, converged = FALSE)
}

cdp_multinomial_lambda = function(CLR, y, method, nlambda = 50){
  Z = sweep(CLR, 2, colMeans(CLR))
  gradient = crossprod(Z, sweep(-y, 2, colMeans(y), '+')) / nrow(Z)
  largest = max(vapply(seq_len(ncol(y)), function(k){
    if(method == 'L1-coda') max(abs(gradient[,k])) else cdp_lambda_max(gradient[,k], method)
  }, numeric(1)))
  largest = max(largest, .Machine$double.eps)
  ratio = if(nrow(Z) > ncol(Z)) 1e-3 else 1e-2
  largest * exp(seq(0, log(ratio), length.out = nlambda))
}

cdp_multinomial_path = function(CLR, y, lambda, method){
  centres = colMeans(CLR)
  Z = sweep(CLR, 2, centres)
  # The largest eigenvalue of diag(p) - p p' is at most 1/2.
  L = 0.5 * svd(cbind(1, Z), nu = 0, nv = 0)$d[1]^2 / nrow(Z)
  a = log(colMeans(y)); a = a - mean(a)
  b = matrix(0, ncol(Z), ncol(y))
  intercept = matrix(0, ncol(y), length(lambda))
  beta = array(0, c(ncol(Z), ncol(y), length(lambda)),
               dimnames = list(colnames(CLR), colnames(y), NULL))
  converged = logical(length(lambda))
  for(i in seq_along(lambda)){
    fit = cdp_fit_multinomial(Z, y, lambda[i], a, b, L, method)
    a = fit$a; b = fit$beta
    raw_intercept = a - drop(centres %*% b)
    intercept[,i] = raw_intercept - mean(raw_intercept)
    beta[,,i] = b
    converged[i] = fit$converged
  }
  list(intercept = intercept, beta = beta, converged = converged)
}

cdp_multinomial_cv = function(CLR, y, method, foldid, lambda = NULL){
  if(is.null(lambda)) lambda = cdp_multinomial_lambda(CLR, y, method)
  fit = cdp_multinomial_path(CLR, y, lambda, method)
  folds = max(foldid)
  loss = matrix(NA_real_, nrow(y), length(lambda))
  preval = array(NA_real_, c(nrow(y), ncol(y), length(lambda)))
  converged = fit$converged
  for(fold in seq_len(folds)){
    train = foldid != fold
    validation = cdp_multinomial_path(CLR[train,,drop = FALSE], y[train,,drop = FALSE], lambda, method)
    converged = converged & validation$converged
    for(i in seq_along(lambda)){
      eta = sweep(CLR[!train,,drop = FALSE] %*% validation$beta[,,i],
                  2, validation$intercept[,i], '+')
      preval[!train,,i] = eta
      loss[!train,i] = 2 * cdp_multinomial_loss(y[!train,,drop = FALSE], eta)
    }
  }
  c(fit, cdp_multinomial_cv_statistics(loss, foldid),
    list(lambda = lambda, preval = preval, usable = converged))
}

cdp_multinomial_cv_statistics = function(loss, foldid){
  folds = max(foldid)
  cvm = colMeans(loss)
  fold_means = vapply(seq_len(folds), function(fold) colMeans(loss[foldid == fold,,drop = FALSE]),
                      numeric(ncol(loss)))
  weights = tabulate(foldid, nbins = folds) / length(foldid)
  list(cvm = cvm, cvsd = sqrt(drop((fold_means - cvm)^2 %*% weights) / (folds - 1)))
}

cdp_multinomial_glmnet = function(CLR, y, categories, foldid){
  response = factor(categories[max.col(y, ties.method = 'first')], levels = categories)
  cv = glmnet::cv.glmnet(CLR, response, family = 'multinomial', foldid = foldid,
                         standardize = FALSE, type.multinomial = 'ungrouped',
                         type.measure = 'deviance', nlambda = 50, keep = TRUE)
  gamma = array(0, c(ncol(CLR), length(categories), length(cv$lambda)),
                dimnames = list(colnames(CLR), categories, NULL))
  beta = gamma
  for(k in seq_along(categories)){
    coefficients = as.matrix(cv$glmnet.fit$beta[[categories[k]]])
    gamma[,k,] = coefficients
    beta[,k,] = sweep(coefficients, 2, colMeans(coefficients))
  }
  intercept = cv$glmnet.fit$a0[categories,,drop = FALSE]
  intercept = sweep(intercept, 2, colMeans(intercept))
  preval = cv$fit.preval[,categories,,drop = FALSE]
  usable = apply(preval, 3, function(values) all(is.finite(values)))
  loss = vapply(seq_along(cv$lambda), function(i) 2 * cdp_multinomial_loss(y, preval[,,i]),
                 numeric(nrow(y)))
  c(list(lambda = cv$lambda, intercept = intercept, beta = beta, gamma = gamma,
          preval = preval, usable = usable), cdp_multinomial_cv_statistics(loss, foldid))
}


cdp_lasso_svg = function(draw){
  path = tempfile(fileext = '.svg')
  grDevices::svg(path, width = PLOT_WIDTH, height = PLOT_HEIGTH)
  on.exit(grDevices::dev.off())
  draw()
  path
}

cdp_analysis_multinomial = function(){
  method = V1
  categories = unique(as.character(GROUP))
  K = length(categories)
  parts = colnames(X)
  n = nrow(X); D = ncol(X)
  y = outer(as.character(GROUP), categories, '==') * 1.0
  colnames(y) = categories
  CLR = coda.base::coordinates(X, 'clr')
  colnames(CLR) = parts
  set.seed(1234567)
  foldid = cdp_stratified_folds(GROUP, V3)
  # glmnet cannot fit a design with no varying columns. Its intercept-only
  # model is also handled by the proximal solver, without dropping categories.
  constant = all(vapply(seq_len(D), function(j) all(CLR[,j] == CLR[1,j]), logical(1)))
  fit = if(method == 'L1-coda' && !constant){
    cdp_multinomial_glmnet(CLR, y, categories, foldid)
  }else{
    cdp_multinomial_cv(CLR, y, method, foldid)
  }
  usable = which(fit$usable & is.finite(fit$cvm) & is.finite(fit$cvsd))
  if(length(usable) == 0)
    stop('No lambda has complete, converged cross-validation fits. Try fewer parts or more observations.')
  lambda = fit$lambda[usable]
  cvm = fit$cvm[usable]; cvsd = fit$cvsd[usable]
  minimum = which.min(cvm)
  one_se = which.max(ifelse(cvm <= cvm[minimum] + cvsd[minimum], lambda, -Inf))
  selected = if(V2 == '1-SE rule') one_se else minimum
  index = usable[selected]
  beta = fit$beta[,,index]
  intercept = fit$intercept[,index]
  probabilities = cdp_softmax(sweep(CLR %*% beta, 2, intercept, '+'))
  cv_probabilities = cdp_softmax(fit$preval[,,index])
  colnames(probabilities) = colnames(cv_probabilities) = categories
  fitted_class = categories[max.col(probabilities, ties.method = 'first')]
  cv_class = categories[max.col(cv_probabilities, ties.method = 'first')]
  confusion = table(factor(as.character(GROUP), levels = categories),
                     factor(cv_class, levels = categories), dnn = c('Observed', 'Predicted'))

  coefficients = do.call(rbind, lapply(seq_len(K), function(k){
    data.frame(category = categories[k], term = c('(Intercept)', parts),
                clr.coefficient = c(intercept[k], beta[,k]))
  }))
  contrasts = do.call(rbind, lapply(seq.int(2, K), function(k){
    data.frame(category = categories[k], reference = categories[1], term = c('(Intercept)', parts),
                log.odds.coefficient = c(intercept[k] - intercept[1], beta[,k] - beta[,1]))
  }))
  probability_names = paste0(make.names(categories, unique = TRUE), '.p')
  predictions = data.frame(observation = as.numeric(seq_len(n)), observed = as.character(GROUP),
                            fitted.class = fitted_class, cv.class = cv_class, fold = as.numeric(foldid))
  for(k in seq_len(K)){
    predictions[[paste0('fitted.', probability_names[k])]] = probabilities[,k]
    predictions[[paste0('cv.', probability_names[k])]] = cv_probabilities[,k]
  }
  confusion_table = data.frame(observed = categories)
  for(k in seq_len(K)) confusion_table[[paste0('predicted.', make.names(categories, unique = TRUE)[k])]] = as.numeric(confusion[,k])

  text_output = c('PENALIZED MULTINOMIAL REGRESSION WITH A COMPOSITIONAL EXPLANATORY VARIABLE',
    sprintf('Method: %s; the penalty is summed over categories (intercepts unpenalized)', method),
    sprintf('Observations: %d, parts: %d, categories: %d, stratified CV folds: %d', n, D, K, max(foldid)),
    sprintf('Categories: %s', paste(categories, collapse = ', ')),
    if(any(probability_names != paste0(categories, '.p')))
      paste('Probability columns:', paste(sprintf("'%s' -> %s", categories, probability_names), collapse = '; ')),
    if(max(foldid) < V3) sprintf('CV folds reduced from %d to %d to retain every category in each fold.', V3, max(foldid)),
    '',
    sprintf('lambda with minimum CV deviance: %.6g (deviance %.6g)', lambda[minimum], cvm[minimum]),
    sprintf('lambda with the 1-SE rule:      %.6g (deviance %.6g)', lambda[one_se], cvm[one_se]),
    sprintf('Selected lambda: %.6g (%s)', lambda[selected], V2),
    sprintf('Complete, converged CV paths: %d of %d', length(usable), length(fit$lambda)),
    '',
    'Class-specific clr coefficients sum to zero over parts.',
    sprintf("Log-odds contrasts use reference category '%s'.", categories[1]),
    'Coefficients and reference contrasts are returned in separate tables.',
    '', 'Confusion matrix from out-of-fold predictions at the selected lambda:',
    capture.output(print(confusion)),
    sprintf('Out-of-fold accuracy: %.4f', mean(cv_class == as.character(GROUP))),
    sprintf('Out-of-fold multinomial deviance: %.6g',
            2 * mean(cdp_multinomial_loss(y, fit$preval[,,index]))),
    'These predictions use the same cross-validation folds used to choose lambda.', '')

  for(k in seq_len(K)){
    text_output = c(text_output, sprintf("Category '%s':", categories[k]))
    if(method == 'L1-clr'){
      selected_parts = parts[abs(beta[,k]) > 1e-8 * max(1, abs(beta[,k]))]
      text_output = c(text_output, paste('  Selected parts:', if(length(selected_parts)) paste(selected_parts, collapse = ', ') else 'none'))
    }else if(method == 'L1-coda'){
      median_value = if(is.null(fit$gamma)) median(beta[,k]) else -mean(fit$gamma[,k,index])
      at_median = abs(beta[,k] - median_value) <= 1e-8 * max(1, abs(beta[,k]))
      text_output = c(text_output, sprintf('  Coefficient median: %.6f', median_value),
        paste('  Parts at the median:', if(any(at_median)) paste(parts[at_median], collapse = ', ') else 'none'),
        paste('  Parts away from the median:', if(any(!at_median)) paste(parts[!at_median], collapse = ', ') else 'none'))
    }else{
      text_output = c(text_output, cdp_equal_groups(beta[,k], parts))
    }
  }

  graphs = c('Cross-validation' = cdp_lasso_svg(function(){
    plot(log(lambda), cvm, pch = 20, col = 'red', ylim = range(c(cvm - cvsd, cvm + cvsd)),
         xlab = 'log(lambda)', ylab = 'Multinomial deviance', main = 'Stratified cross-validation')
    nonzero = cvsd > 0
    if(any(nonzero)) arrows(log(lambda[nonzero]), cvm[nonzero] - cvsd[nonzero], log(lambda[nonzero]),
                           cvm[nonzero] + cvsd[nonzero], length = 0.02, angle = 90, code = 3, col = 'grey50')
    abline(v = log(lambda[c(minimum, one_se)]), lty = c(2, 3))
  }))
  for(k in seq_len(K)){
    paths = matrix(fit$beta[,k,usable], nrow = D)
    path_file = cdp_lasso_svg(function(){
      matplot(log(lambda), t(paths), type = 'l', lty = 1, col = seq_len(D),
              xlab = 'log(lambda)', ylab = 'clr coefficient', main = sprintf('%s: %s', method, categories[k]))
      abline(h = 0, col = 'grey'); abline(v = log(lambda[selected]), lty = 2)
      if(method == 'L1-coda'){
        medians = if(is.null(fit$gamma)) apply(paths, 2, median) else
          -colMeans(matrix(fit$gamma[,k,usable], nrow = D))
        lines(log(lambda), medians, col = adjustcolor('black', alpha.f = 0.3), lwd = 5)
      }
      legend_text = if(D <= 12) parts else character(0)
      legend_color = if(D <= 12) grDevices::palette()[((seq_len(D) - 1) %% length(grDevices::palette())) + 1] else character(0)
      legend_width = rep(1, length(legend_text))
      if(method == 'L1-coda'){
        legend_text = c(legend_text, 'median')
        legend_color = c(legend_color, adjustcolor('black', alpha.f = 0.3))
        legend_width = c(legend_width, 5)
      }
      if(length(legend_text)) legend('topright', legend = legend_text, col = legend_color,
                                    lty = 1, lwd = legend_width, cex = 0.7, bty = 'n')
    })
    graphs = c(graphs, setNames(path_file, paste('Coefficients:', categories[k])))
  }
  new_data = list()
  if(V4){
    new_data = as.data.frame(probabilities)
    names(new_data) = probability_names
    new_data[['lasso.class']] = fitted_class
  }
  list(text = text_output, dataframe = list(lasso_coefficients = coefficients,
       lasso_class_contrasts = contrasts, lasso_predictions = predictions,
       lasso_confusion_cv = confusion_table,
       lasso_cv = data.frame(lambda = lambda, deviance = cvm, standard.error = cvsd)),
       graph = graphs, new_data = new_data)
}


cdp_analysis = function(){
  if(exists('GROUP') && length(unique(GROUP)) > 2) return(cdp_analysis_multinomial())
  method = V1
  use_1se = V2 == '1-SE rule'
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
  foldid = if(exists('GROUP')) cdp_stratified_folds(GROUP, nfolds) else
    sample(rep(1:nfolds, length.out = n))
  nfolds = max(foldid)

  CLR = coda.base::coordinates(X, 'clr')
  colnames(CLR) = parts

  if(method == 'L1-coda'){
    method_text = "Method: L1-coda, penalty on the deviations of the log-coefficients from their median"
    cvfit = glmnet::cv.glmnet(CLR, y, family = family, foldid = foldid, standardize = FALSE,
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
  i_sel = if(use_1se) i_1se else i_min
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
    if(nfolds < V3) sprintf("CV folds reduced from %d to %d for stratification.", V3, nfolds),
    "",
    sprintf("lambda with minimum CV error: %.6g (%s %.6g)", lambda[i_min], error_name, cvm[i_min]),
    sprintf("lambda with the 1-SE rule:    %.6g (%s %.6g)", lambda[i_1se], error_name, cvm[i_1se]),
    sprintf("Selected lambda: %.6g (%s)", lambda[i_sel], if(use_1se) "1-SE rule" else "minimum CV error"),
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
  if(method == 'L1-coda'){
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
  if(method == 'L1-coda'){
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
  if(method == 'L1-coda'){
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

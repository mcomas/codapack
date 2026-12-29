# Rscript --vanilla tools/tests/test_lasso_plr_glmnet.R [installed Rscripts]
# This suite is also run from the installer numerical-test entry point.
args = commandArgs(trailingOnly = TRUE)
scripts = if(length(args)) args[1] else 'Rscripts'
stopifnot(requireNamespace('glmnet', quietly = TRUE), requireNamespace('coda.base', quietly = TRUE))
e = new.env(parent = globalenv())
sys.source(file.path(scripts, '.cdp_helper_functions.R'), e)
sys.source(file.path(scripts, 'cdp_lasso_regularization.R'), e)
check = function(condition, message) if(!isTRUE(condition)) stop(message, call. = FALSE)
close = function(a, b, tol = 1e-6){
  error = max(abs(a - b))
  check(is.finite(error) && error <= tol, sprintf('Numerical difference %.6g exceeds %.6g', error, tol))
}
predict_path = function(CLR, fit) sweep(CLR %*% fit$beta, 2, fit$a0, '+')
check_certificate = function(CLR, y, fit){
  Z = sweep(CLR, 2, colMeans(CLR)); yc = y - mean(y)
  check(all(fit$converged), 'An uncertified PLR model was accepted')
  close(colSums(fit$beta), rep(0, length(fit$lambda)), 1e-9)
  for(i in seq_along(fit$lambda)){
    b = fit$beta[,i]; residual = yc - drop(Z %*% b)
    # Independent pairwise sum, not the sorted penalty used by the solver.
    penalty = sum(abs(outer(b, b, '-'))) / (2 * (length(b) - 1))
    primal = mean(residual^2)/2 + fit$lambda[i] * penalty
    close(fit$primal[i], primal, 1e-9 * max(1, primal))
    check(fit$dual.gap[i] <= 1e-6 * max(1, primal), 'Gaussian dual gap exceeds its tolerance')
    certificate = e$cdp_plr_gaussian_certificate(Z, yc, fit$lambda[i], b)
    check(certificate$dual <= primal + 1e-9 * max(1, primal), 'Dual bound exceeds the primal')
    close(certificate$gap, fit$dual.gap[i], 1e-10)
  }
}

# Exhaustive low-dimensional pricing checks verify the O(D log D) oracle
# against EVERY balance, including complements through signed coefficients.
set.seed(716)
for(D in 2:8){
  A = e$cdp_plr_atoms(D)
  check(identical(dim(A), c(D, as.integer(2^(D-1)-1))), 'Incorrect all-balance dictionary size')
  close(colSums(A), rep(0, ncol(A)), 1e-12)
  check(all(A[1,] > 0) && !anyDuplicated(as.data.frame(t(A))), 'Noncanonical/duplicated balances')
  for(j in seq_len(ncol(A))){
    b = A[,j]
    close(sum(abs(outer(b, b, '-'))) / (2 * (D-1)), 1, 1e-12)
  }
  for(i in 1:10){
    g = rnorm(D) + 10
    close(e$cdp_plr_dual_norm(g), max(abs(drop(crossprod(A, g)))), 1e-12)
  }
  close(e$cdp_plr_dual_norm(rep(9, D)), 0, 1e-12)
}

# Orthogonal design: the solution has two exactly tied groups with magnitude
# max(1 - 2*lambda/3, 0). This independently checks the D-1 normalization,
# intercept, fusion, and all-balance/proximal equivalence.
D = 4; n = 2 * D
raw = sqrt(D) * rbind(diag(D), -diag(D))
CLR = raw - rowMeans(raw)
colnames(CLR) = paste0('p', 1:D)
truth = c(-1, -1, 1, 1)
y = 7 + drop(CLR %*% truth)
lambda = c(2, 0.6, 0.06)
expected = outer(truth, pmax(1 - 2 * lambda / 3, 0))
for(backend in c('balances', 'proximal')){
  fit = e$cdp_plr_path(CLR, y, 'gaussian', lambda, backend)
  close(fit$beta, expected, 1e-6)
  close(fit$a0, rep(7, length(lambda)), 1e-10)
  close(fit$beta[1,], fit$beta[2,], 1e-9)
  close(fit$beta[3,], fit$beta[4,], 1e-9)
  check_certificate(CLR, y, fit)
}
bad = e$cdp_plr_gaussian_certificate(CLR, y - mean(y), 0.06, rep(0, D))
check(bad$gap > 0.1, 'A nonoptimal zero model passed the gap certificate')
overfit = e$cdp_plr_gaussian_certificate(CLR, y - mean(y), 0.6, truth)
check(overfit$violation < 1e-12 && overfit$gap > 0.1,
      'Dual feasibility alone was mistaken for primal optimality')

# For two parts the normalized PLR and CLR L1 penalties coincide.
z = rnorm(70, 2); two = cbind(A = z, B = -z)
response = 9 + z + rnorm(70, sd = 0.3)
plr = e$cdp_plr_path(two, response, 'gaussian', c(0.3, 0.03))
clr = e$cdp_clr_path(two, response, 'gaussian', c(0.3, 0.03))
close(predict_path(two, plr), predict_path(two, clr), 1e-5)
check(all(plr$backend == 'balances'), 'Two-part padding did not use glmnet')
automatic = e$cdp_plr_path(two, response, 'gaussian')
check(length(automatic$lambda) == 50 && any(automatic$beta != 0), 'NULL lambda produced an empty PLR path')
check(all(diff(automatic$lambda) < 0), 'Automatic PLR lambda path is not descending')

# Memory policy must reject exponential dictionaries BEFORE allocating them.
check(e$cdp_plr_backend(100, 8) == 'balances', 'Small dictionary was not selected')
check(e$cdp_plr_backend(100, 14) == 'proximal', 'Exponential dictionary was not capped')
check(e$cdp_plr_backend(100000, 8) == 'proximal', 'Dense design memory was not capped')
check(e$cdp_plr_backend(100, 1000000) == 'proximal', 'Large dimension was not guarded')
check(tryCatch({e$cdp_plr_atoms(20); FALSE}, error = function(error) TRUE), 'Oversized atom generation was allowed')

# Check scalar-response CV for both automatic routes, including fold-local
# centering/intercepts, sample-size scaling, certificates and held-out losses.
n = 60
for(D in c(5, 20)){
  raw = matrix(rnorm(n * D), n, D)
  CLR = raw - rowMeans(raw)
  colnames(CLR) = paste0('p', seq_len(D))
  y = 8 + raw[,1] - raw[,D] + rnorm(n, sd = 0.3)
  lambda = c(0.5, 0.1, 0.03)
  fit = e$cdp_plr_path(CLR, y, 'gaussian', lambda)
  check_certificate(CLR, y, fit)
  if(D > 13) check(all(fit$backend == 'proximal'), 'Large model constructed all balances')
  shifted = e$cdp_plr_path(sweep(CLR, 2, seq_len(D)/10), y + 100, 'gaussian', lambda)
  close(shifted$beta, fit$beta, 1e-6)
  close(predict_path(sweep(CLR, 2, seq_len(D)/10), shifted), predict_path(CLR, fit) + 100, 1e-6)
  fold = rep(1:4, length.out = n)
  cv = e$cdp_plr_cv(CLR, y, 'gaussian', fold, lambda)
  check(all(cv$usable), 'A valid certified CV path was rejected')
  gap = numeric(length(lambda))
  for(k in 1:4){
    train = fold != k
    manual = e$cdp_plr_path(CLR[train,,drop = FALSE], y[train], 'gaussian', lambda)
    check_certificate(CLR[train,,drop = FALSE], y[train], manual)
    close(cv$preval[!train,], predict_path(CLR[!train,,drop = FALSE], manual), 1e-10)
    gap = pmax(gap, manual$dual.gap)
  }
  close(cv$cv.dual.gap, gap, 1e-12)
  close(cv$cvm, colMeans((y - cv$preval)^2), 1e-12)
  changed = y; changed[fold == 1] = changed[fold == 1] + 30
  other = e$cdp_plr_cv(CLR, changed, 'gaussian', fold, lambda)
  close(cv$preval[fold == 1,], other$preval[fold == 1,], 1e-10)
}

# Binomial models use the same normalized atoms but a logistic KKT check;
# they must not be certified with the Gaussian dual objective.
for(D in c(5, 20)){
  raw = matrix(rnorm(n * D), n, D); CLR = raw - rowMeans(raw)
  response = rbinom(n, 1, plogis(raw[,1] - raw[,D]))
  fit = e$cdp_plr_path(CLR, response, 'binomial', c(0.2, 0.05))
  check(all(fit$converged) && all(is.na(fit$dual.gap)), 'Incorrect binomial certification')
  close(colSums(fit$beta), c(0, 0), 1e-9)
  for(i in 1:2){
    residual = e$cdp_plr_stationarity(CLR, response, fit$lambda[i], fit$a0[i], fit$beta[,i])
    check(residual <= 1e-6, 'Binomial PLR stationarity failed')
  }
}

# Failed external paths are retried; failed gap certificates are NOT merely
# printed as diagnostics, but exclude the models from CV/selection.
glmnet_fit = e$cdp_lasso_glmnet
e$cdp_lasso_glmnet = function(...) stop('Incomplete glmnet path')
raw = matrix(rnorm(n * 4), n, 4); CLR = raw - rowMeans(raw); y = 4 + raw[,1] - raw[,4]
failed = e$cdp_plr_path(CLR, y, 'gaussian', c(0.3, 0.03))
e$cdp_lasso_glmnet = glmnet_fit
check(all(failed$backend == 'proximal'), 'Incomplete external path was not retried')
check_certificate(CLR, y, failed)
certificate = e$cdp_plr_gaussian_certificate
e$cdp_plr_gaussian_certificate = function(...){
  result = certificate(...)
  result$gap = 1 + abs(result$primal)
  result
}
uncertified = e$cdp_plr_cv(CLR, y, 'gaussian', rep(1:3, length.out = n), c(0.3, 0.03))
e$cdp_plr_gaussian_certificate = certificate
check(!any(uncertified$usable), 'Failed dual-gap certificate was allowed into CV selection')

# Degenerate designs/responses and single-lambda paths remain valid.
constant = e$cdp_plr_path(matrix(0, n, 4), y, 'gaussian', 0.1)
close(constant$beta, matrix(0, 4, 1), 1e-12)
close(constant$a0, mean(y), 1e-12)
constant_y = e$cdp_plr_path(CLR, rep(7, n), 'gaussian', 0.1)
check_certificate(CLR, rep(7, n), constant_y)
close(constant_y$beta, matrix(0, 4, 1), 1e-12)

# Application output includes the solver and certificates, and remains
# invariant to per-observation closure for both lambda-selection rules.
colnames(CLR) = paste0('part', 1:4)
e$X = exp(CLR); e$Y = matrix(y, ncol = 1, dimnames = list(NULL, 'response'))
e$V1 = 'L1-plr'; e$V3 = 3; e$V4 = TRUE
e$PLOT_WIDTH = 8; e$PLOT_HEIGHT = 5
for(rule in c('Minimum CV error', '1-SE rule')){
  e$V2 = rule
  result = e$cdp_analysis()
  check(any(grepl('Gaussian primal-dual gap', unlist(result$text))), 'Gap missing from application output')
  check(any(grepl('Solver at selected lambda', unlist(result$text))), 'Solver missing from output')
  check(all(is.finite(result$new_data[[1]])), 'Invalid fitted response')
  e$X = exp(CLR) * exp(seq(-2, 2, length.out = n))
  closed = e$cdp_analysis()
  close(closed$new_data[[1]], result$new_data[[1]], 1e-5)
  e$X = exp(CLR)
  unlink(c(result$graph, closed$graph))
}
cat('PASS: normalized PLR atoms, exhaustive dual oracle, closed-form fusion, dual-gap gating, scalar-response CV, memory guards and application output.\n')

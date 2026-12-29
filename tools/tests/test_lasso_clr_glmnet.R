# Run directly with Rscript --vanilla, or through test_lasso_multinomial.R
# so the same numerical checks run against both installed application bundles.
args = commandArgs(trailingOnly = TRUE)
scripts = if(length(args)) args[1] else 'Rscripts'
stopifnot(requireNamespace('glmnet', quietly = TRUE))
e = new.env(parent = globalenv())
sys.source(file.path(scripts, 'cdp_lasso_regularization.R'), e)
check = function(condition, message) if(!isTRUE(condition)) stop(message, call. = FALSE)
close = function(a, b, tol = 1e-6){
  error = max(abs(a - b))
  check(is.finite(error) && error <= tol, sprintf('Numerical difference %.6g exceeds %.6g', error, tol))
}
predict_path = function(CLR, fit) sweep(CLR %*% fit$beta, 2, fit$a0, '+')
objective = function(CLR, y, fit){
  colMeans((y - predict_path(CLR, fit))^2) / 2 + fit$lambda * colSums(abs(fit$beta))
}
check_fit = function(CLR, y, family, fit, tolerance){
  check(all(fit$converged), 'An unconverged L1-clr fit was accepted')
  close(colSums(fit$beta), rep(0, length(fit$lambda)), 1e-9)
  for(i in seq_along(fit$lambda)){
    residual = e$cdp_clr_stationarity(CLR, y, family, fit$lambda[i], fit$a0[i], fit$beta[,i])
    check(residual <= tolerance * max(1, fit$lambda[i]), 'Constrained KKT residual is too large')
  }
}

# Independent scalar closed form: CLR=(z,-z), beta=(gamma/2,-gamma/2).
# Checks the factor 1/2, lambda normalization, intercept and two-part padding.
set.seed(62)
z = rnorm(80, mean = 2)
CLR = cbind(A = z, B = -z)
y = 9 + 1.5 * z + rnorm(80, sd = 0.3)
lambda = c(2, 0.2, 0.03)
fit = e$cdp_clr_path(CLR, y, 'gaussian', lambda)
gradient = mean((z - mean(z)) * (y - mean(y)))
gamma = sign(gradient) * pmax(abs(gradient) - lambda, 0) / mean((z - mean(z))^2)
close(fit$beta, rbind(gamma / 2, -gamma / 2), 1e-7)
close(fit$a0, mean(y) - mean(z) * gamma, 1e-7)
check(all(fit$backend == 'pairwise'), 'Two-part fit did not use the pairwise solver')
check_fit(CLR, y, 'gaussian', fit, 1e-6)
automatic = e$cdp_clr_path(CLR, y, 'gaussian')
check(length(automatic$lambda) == 50 && any(automatic$beta != 0), 'NULL lambda produced an empty model')
check(all(diff(automatic$lambda) < 0), 'Automatic lambda path is not descending')

# The knot sweep agrees with an independent scalar-root proximal calculation,
# including repeated knots, zero thresholds, constant vectors and wide scales.
reference_prox = function(v, t){
  if(t == 0) return(v - mean(v))
  soft = function(mu) sign(v - mu) * pmax(abs(v - mu) - t, 0)
  mu = stats::uniroot(function(mu) sum(soft(mu)),
                       c(min(v) - t, max(v) + t), tol = 1e-12)$root
  soft(mu)
}
for(v in list(c(0, 0), c(3, 3, 3), c(-2, -2, 0, 2, 2), rnorm(50), 1000 * rnorm(50))){
  for(t in c(0, 0.1, 2, 10000)){
    actual = e$cdp_prox_zero_sum(v, t)
    close(actual, reference_prox(v, t), 1e-8)
    close(sum(actual), 0, 1e-8)
  }
}

# Compare Gaussian/binomial pairwise fits to the independently parameterized
# constrained proximal solver at exactly the same mean-loss lambda values.
n = 90; D = 7
raw = matrix(rnorm(n * D), n, D)
CLR = raw - rowMeans(raw)
colnames(CLR) = paste0('part', seq_len(D))
y = 5 + raw[,1] - raw[,2] + rnorm(n, sd = 0.4)
lambda = c(0.3, 0.08, 0.02)
for(family in c('gaussian', 'binomial')){
  response = if(family == 'gaussian') y else rbinom(n, 1, plogis(raw[,1] - raw[,2]))
  pair = e$cdp_clr_path(CLR, response, family, lambda, 'pairwise')
  exact = e$cdp_clr_path(CLR, response, family, lambda, 'proximal')
  check_fit(CLR, response, family, pair, 1e-6)
  check_fit(CLR, response, family, exact, 1e-6)
  check(all(pair$backend == 'pairwise'), 'Affordable nondegenerate path unexpectedly fell back')
  close(predict_path(CLR, pair), predict_path(CLR, exact), 2e-5)
}

# High-dimensional candidates keep exact zeros and the zero-sum representation.
# Approximate fits must satisfy the original constrained objective, not just
# the augmented objective. Weak pseudo-observations trigger exact refinement.
D = 60
raw = matrix(rnorm(n * D), n, D)
CLR = raw - rowMeans(raw)
colnames(CLR) = paste0('part', seq_len(D))
y = 3 + raw[,1] - raw[,2] + 0.5 * raw[,3] - 0.5 * raw[,4] + rnorm(n, sd = 0.4)
lambda = c(0.6, 0.2, 0.05, 0.01)
approx = e$cdp_clr_path(CLR, y, 'gaussian', lambda, 'augmented')
check_fit(CLR, y, 'gaussian', approx, 1.01e-4)
check(any(approx$backend == 'augmented'), 'No checked approximation was retained')
check(any(approx$beta == 0), 'Canonicalization destroyed all sparse zeros')
exact = e$cdp_clr_path(CLR, y, 'gaussian', lambda, 'proximal')
close(objective(CLR, y, approx), objective(CLR, y, exact), 2e-5)
weak = e$cdp_clr_path(CLR, y, 'gaussian', lambda, 'augmented', rho = 1e-6)
check(any(weak$backend == 'proximal'), 'An inaccurate pseudo-observation was accepted')
check_fit(CLR, y, 'gaussian', weak, 1.01e-4)
shifted = e$cdp_clr_path(sweep(CLR, 2, seq_len(D) / 10), y + 100,
                        'gaussian', lambda, 'augmented')
close(shifted$beta, approx$beta, 1e-8)
close(predict_path(sweep(CLR, 2, seq_len(D) / 10), shifted), predict_path(CLR, approx) + 100, 1e-8)

# Memory policy: cap both pair count and the n-by-pairs allocation before
# constructing the pairwise design. Non-Gaussian large fits remain exact.
check(e$cdp_clr_backend(100, 20) == 'pairwise', 'Low dimension did not select pairwise')
check(e$cdp_clr_backend(100, 101) == 'augmented', 'Pair count was not capped')
check(e$cdp_clr_backend(1000000, 5) == 'augmented', 'Design memory was not capped')
check(e$cdp_clr_backend(100, 101, family = 'binomial') == 'proximal', 'Gaussian approximation selected for binomial')
rejected = tryCatch({e$cdp_clr_path(CLR, as.numeric(y > median(y)), 'binomial', lambda, 'augmented'); FALSE}, error = function(error) TRUE)
check(rejected, 'A Gaussian pseudo-observation was used for logistic regression')

# CV includes only held-out real observations. Training centering and the
# pseudo-observation are rebuilt inside each training fold, with fixed lambda.
CLR = CLR[,1:8]; CLR = CLR - rowMeans(CLR)
fold = rep(1:4, length.out = n)
cv = e$cdp_clr_cv(CLR, y, 'gaussian', fold, lambda)
for(k in 1:4){
  train = fold != k
  manual = e$cdp_clr_path(CLR[train,,drop = FALSE], y[train], 'gaussian', lambda)
  close(cv$preval[!train,], predict_path(CLR[!train,,drop = FALSE], manual), 1e-10)
}
changed = y; changed[fold == 1] = changed[fold == 1] + 50
cv_changed = e$cdp_clr_cv(CLR, changed, 'gaussian', fold, lambda)
close(cv$preval[fold == 1,], cv_changed$preval[fold == 1,], 1e-10)
close(cv$cvm, colMeans((y - cv$preval)^2), 1e-12)
check(length(cv$usable) == length(lambda) && all(cv$usable), 'CV accepted an incomplete path')

# Exercise the automatically selected augmented CV path as well as pairwise.
# In particular, n/(n+1), rho and the response mean must use each training set.
raw = matrix(rnorm(60 * 101), 60, 101)
CLR_high = raw - rowMeans(raw)
response = 8 + raw[,1] - raw[,2] + rnorm(60, sd = 0.3)
fold_high = rep(1:3, length.out = 60)
lambda_high = c(0.3, 0.05)
cv_high = e$cdp_clr_cv(CLR_high, response, 'gaussian', fold_high, lambda_high)
check(!any(cv_high$backend == 'pairwise'), 'High-dimensional CV allocated pairwise contrasts')
check(all(cv_high$usable), 'High-dimensional CV did not converge')
for(k in 1:3){
  train = fold_high != k
  manual = e$cdp_clr_path(CLR_high[train,,drop = FALSE], response[train],
                          'gaussian', lambda_high, 'augmented')
  close(cv_high$preval[!train,], predict_path(CLR_high[!train,,drop = FALSE], manual), 1e-10)
}
changed = response; changed[fold_high == 1] = changed[fold_high == 1] - 25
cv_changed = e$cdp_clr_cv(CLR_high, changed, 'gaussian', fold_high, lambda_high)
close(cv_high$preval[fold_high == 1,], cv_changed$preval[fold_high == 1,], 1e-10)
close(cv_high$cvm, colMeans((response - cv_high$preval)^2), 1e-12)
binary = as.numeric(seq_len(nrow(CLR_high)) %% 2 == 0)
binary_high = e$cdp_clr_path(CLR_high, binary, 'binomial', lambda_high)
check(all(binary_high$backend == 'proximal'), 'Large binomial path used a Gaussian approximation')
check_fit(CLR_high, binary, 'binomial', binary_high, 1e-6)

# External solver failure must fall back rather than accepting a shortened or
# unusable path. Conversely, an unconverged fold must mark that lambda unusable.
glmnet_fit = e$cdp_lasso_glmnet
e$cdp_lasso_glmnet = function(...) stop('Incomplete glmnet path')
failed = e$cdp_clr_path(CLR, y, 'gaussian', lambda, 'pairwise')
e$cdp_lasso_glmnet = glmnet_fit
check(all(failed$backend == 'proximal') && all(failed$converged), 'Incomplete glmnet path did not fall back')
check_fit(CLR, y, 'gaussian', failed, 1e-6)
original_path = e$cdp_clr_path
e$cdp_clr_path = function(CLR, ...){
  fit = original_path(CLR, ...)
  if(nrow(CLR) < n) fit$converged[2] = FALSE
  fit
}
incomplete_cv = e$cdp_clr_cv(CLR, y, 'gaussian', fold, lambda)
e$cdp_clr_path = original_path
check(incomplete_cv$usable[1] && !incomplete_cv$usable[2], 'An unconverged CV lambda was not excluded')

# Constant compositions/responses and single-lambda paths remain valid, even
# though glmnet rejects these designs or cannot standardize a constant y.
constant = e$cdp_clr_path(matrix(0, n, 4), y, 'gaussian', 0.1)
close(constant$beta, matrix(0, 4, 1), 1e-12)
close(constant$a0, mean(y), 1e-12)
constant_y = e$cdp_clr_path(CLR, rep(7, n), 'gaussian', 0.1)
close(constant_y$beta, matrix(0, ncol(CLR), 1), 1e-12)
close(constant_y$a0, 7, 1e-12)
cat('PASS: L1-clr pairwise equivalence, lambda scale/default, intercepts, sparse checked approximation, exact fallback, memory budget and held-out CV.\n')

# Run with Rscript --vanilla tools/tests/test_lasso_multinomial.R [Rscripts directory].
# Base-R assertions; also exercises the R scripts from installed packages in CI.
args = commandArgs(trailingOnly = TRUE)
scripts = if(length(args)) args[1] else 'Rscripts'
stopifnot(requireNamespace('coda.base', quietly = TRUE), requireNamespace('glmnet', quietly = TRUE))
e = new.env(parent = globalenv())
sys.source(file.path(scripts, '.cdp_helper_functions.R'), envir = e)
sys.source(file.path(scripts, 'cdp_lasso_regularization.R'), envir = e)
check = function(condition, message) if(!isTRUE(condition)) stop(message, call. = FALSE)
close = function(a, b, tol = 1e-5){
  difference = max(abs(a - b))
  check(is.finite(difference) && difference < tol,
        sprintf('Numerical comparison failed for %s: %.6g (tolerance %.6g)',
                paste(deparse(substitute(a)), collapse = ' '), difference, tol))
}
set.seed(101)
group = rep(c('low', 'middle', 'high'), each = 30)
raw = matrix(rnorm(360), 90, 4)
raw[group == 'low', 1] = raw[group == 'low', 1] + 1
raw[group == 'middle', 2] = raw[group == 'middle', 2] + 1
raw[group == 'high', 3] = raw[group == 'high', 3] + 1
composition = exp(raw)
colnames(composition) = paste0('part', 1:4)
e$X = composition; e$GROUP = group
e$V2 = 'Minimum CV error'; e$V3 = 3; e$V4 = TRUE
e$PLOT_WIDTH = 8; e$PLOT_HEIGHT = 5
check(is.null(e$cdp_check()), 'A valid categorical response was rejected')

# Stable probabilities, including logits too large to exponentiate directly.
close(rowSums(e$cdp_softmax(matrix(c(10000, 0, -10000, 9999, 0, -9999), 2, 3))), rep(1, 2))
check(all(is.finite(e$cdp_multinomial_loss(diag(3)[c(1, 2),], matrix(c(10000, 0, -10000, 9999, 0, -9999), 2, 3)))), 'Loss overflowed')

# Rare categories reduce the fold count; all training and validation folds
# retain every category. Unused factor levels do not create phantom classes.
rare = factor(c(rep('a', 3), rep('b', 8), rep('c', 10)), levels = c('a', 'b', 'c', 'unused'))
set.seed(5)
fold = e$cdp_stratified_folds(rare, 10)
check(max(fold) == 3, 'Rare category did not reduce folds')
for(i in 1:3){
  check(length(unique(as.character(rare[fold == i]))) == 3, 'A validation fold lost a category')
  check(length(unique(as.character(rare[fold != i]))) == 3, 'A training fold lost a category')
}
original_group = e$GROUP
e$GROUP = c(rep('rare', 2), rep('common', 88))
check(grepl('at least three', e$cdp_check()), 'Singleton/rare category was accepted')
e$GROUP = original_group

Z = raw - rowMeans(raw)
y = outer(group, unique(group), '==') * 1.0
colnames(y) = unique(group)
set.seed(10)
fold = e$cdp_stratified_folds(group, 3)

# All three class-wise penalties satisfy the proximal stationarity condition,
# preserve zero sums over parts, and are equivariant to a category permutation.
for(method in c('L1-clr', 'L1-coda', 'L1-plr')){
  lambda = c(0.1, 0.03)
  path = e$cdp_multinomial_path(Z, y, lambda, method)
  check(all(path$converged), paste('Solver did not converge:', method))
  beta = path$beta[,,2]; a = path$intercept[,2]
  close(colSums(beta), rep(0, 3), 1e-8)
  residual = e$cdp_softmax(sweep(Z %*% beta, 2, a, '+')) - y
  close(colMeans(residual), rep(0, 3))
  gradient = crossprod(Z, residual) / nrow(Z)
  prox = e$cdp_multinomial_prox(method)
  mapped = vapply(1:3, function(k) prox(beta[,k] - gradient[,k], lambda[2]), numeric(4))
  close(beta, mapped)
  scaled = e$cdp_multinomial_path(8 * Z, y, 8 * lambda, method)
  check(all(scaled$converged), 'Rescaled design did not converge')
  close(e$cdp_softmax(sweep(8 * Z %*% scaled$beta[,,2], 2, scaled$intercept[,2], '+')),
        e$cdp_softmax(sweep(Z %*% beta, 2, a, '+')), 2e-5)
  permutation = c(3, 1, 2)
  permuted = e$cdp_multinomial_path(Z, y[,permutation], lambda, method)
  close(e$cdp_softmax(sweep(Z %*% permuted$beta[,,2], 2, permuted$intercept[,2], '+')),
        e$cdp_softmax(sweep(Z %*% beta, 2, a, '+'))[,permutation])

  # Predictions for a held-out fold are unchanged when only its responses change,
  # at a fixed lambda grid. This verifies exclusion from each training fit.
  cv = e$cdp_multinomial_cv(Z, y, method, fold, lambda)
  changed = y
  changed[fold == 1,] = y[fold == 1,permutation]
  cv_changed = e$cdp_multinomial_cv(Z, changed, method, fold, lambda)
  close(cv$preval[fold == 1,,], cv_changed$preval[fold == 1,,], 1e-10)
}

# Independent glmnet comparison for the median L1 penalty. The coefficient
# representation may differ by class-common shifts, so compare probabilities.
path = e$cdp_multinomial_path(Z, y, c(0.1, 0.03), 'L1-coda')
reference_args = list(x = Z, y = factor(group, levels = unique(group)), family = 'multinomial',
                       lambda = c(0.1, 0.03), standardize = FALSE, type.multinomial = 'ungrouped')
if('control' %in% names(formals(glmnet::glmnet))) reference_args$control = list(thresh = 1e-12) else
  reference_args$thresh = 1e-12
reference = do.call(glmnet::glmnet, reference_args)
close(e$cdp_softmax(sweep(Z %*% path$beta[,,2], 2, path$intercept[,2], '+')),
      predict(reference, Z, s = 0.03, type = 'response')[,,1], 2e-5)

# With two parts the three compositional penalties coincide. Also cover more
# response categories than explanatory parts, without dropped matrix dimensions.
two_parts = cbind(raw[,1] - raw[,2], raw[,2] - raw[,1])
four_categories = diag(4)[rep(1:4, length.out = 90),]
two_part_predictions = lapply(c('L1-clr', 'L1-coda', 'L1-plr'), function(method){
  fit = e$cdp_multinomial_path(two_parts, four_categories, c(0.1, 0.03), method)
  check(all(fit$converged), 'Two-part model did not converge')
  e$cdp_softmax(sweep(two_parts %*% fit$beta[,,2], 2, fit$intercept[,2], '+'))
})
close(two_part_predictions[[1]], two_part_predictions[[2]])
close(two_part_predictions[[1]], two_part_predictions[[3]])

# Full application output: finite probabilities, clr constraints, interpretable
# contrasts, honest out-of-fold confusion counts, and closure invariance.
for(method in c('L1-clr', 'L1-coda', 'L1-plr')){
  e$V1 = method
  result = e$cdp_analysis()
  predictions = result$dataframe$lasso_predictions
  fitted_columns = grep('^fitted[.].*[.]p$', names(predictions))
  cv_columns = grep('^cv[.].*[.]p$', names(predictions))
  check(length(fitted_columns) == 3 && length(cv_columns) == 3, 'Probability columns are missing')
  p = as.matrix(predictions[,fitted_columns]); p_cv = as.matrix(predictions[,cv_columns])
  close(rowSums(p), rep(1, 90), 1e-10)
  close(rowSums(p_cv), rep(1, 90), 1e-10)
  check(all(is.finite(p)) && all(p >= 0 & p <= 1), 'Invalid fitted probabilities')
  check(all(is.finite(p_cv)) && all(p_cv >= 0 & p_cv <= 1), 'Invalid CV probabilities')
  coefficients = result$dataframe$lasso_coefficients
  for(category in unique(group)){
    b = coefficients$clr.coefficient[coefficients$category == category & coefficients$term != '(Intercept)']
    close(sum(b), 0, 1e-8)
  }
  contrasts = result$dataframe$lasso_class_contrasts
  for(k in 2:3){
    terms = contrasts[contrasts$category == unique(group)[k],]
    eta = terms$log.odds.coefficient[1] + drop(Z %*% terms$log.odds.coefficient[-1])
    close(log(p[,k] / p[,1]), eta, 1e-8)
  }
  expected = table(factor(group, levels = unique(group)), factor(predictions$cv.class, levels = unique(group)))
  close(as.matrix(result$dataframe$lasso_confusion_cv[,-1]), unname(expected), 1e-10)
  check(sum(expected) == 90 && all(table(predictions$fold, predictions$observed) > 0), 'CV predictions lost observations or classes')
  check(length(result$graph) == 4 && all(file.exists(result$graph)), 'A diagnostic plot is missing')
  check(length(result$new_data) == 4, 'Optional probabilities/class were not returned')

  e$X = composition * exp(seq(-3, 3, length.out = 90))
  closed = e$cdp_analysis()
  close(as.matrix(closed$dataframe$lasso_predictions[,fitted_columns]), p, 3e-4)
  e$X = composition
  unlink(c(result$graph, closed$graph))
}

# The 1-SE choice is at least as penalized as the minimum-error choice;
# unusual labels stay intact while destination probability names remain unique.
e$V1 = 'L1-clr'; e$V2 = '1-SE rule'; e$V4 = FALSE
e$GROUP = c('Class A', 'Class-A', '\u03b1')[match(group, unique(group))]
result = e$cdp_analysis()
check(length(result$new_data) == 0, 'Fitted-values option was ignored')
check(length(unique(names(result$dataframe$lasso_predictions))) == ncol(result$dataframe$lasso_predictions), 'Category labels caused duplicate columns')
check(setequal(result$dataframe$lasso_coefficients$category, unique(e$GROUP)), 'Category labels changed')
cv = result$dataframe$lasso_cv
minimum = which.min(cv$deviance)
allowed = cv$deviance <= cv$deviance[minimum] + cv$standard.error[minimum]
check(cv$lambda[which.max(ifelse(allowed, cv$lambda, -Inf))] >= cv$lambda[minimum], 'Incorrect 1-SE ordering')
unlink(result$graph)

# Degenerate compositions still produce a valid intercept-only multinomial fit.
e$X = matrix(1, 90, 4, dimnames = list(NULL, colnames(composition)))
for(method in c('L1-clr', 'L1-coda', 'L1-plr')){
  e$V1 = method
  result = e$cdp_analysis()
  close(as.matrix(result$dataframe$lasso_predictions[,grep('^fitted[.].*[.]p$', names(result$dataframe$lasso_predictions))]), matrix(1/3, 90, 3))
  unlink(result$graph)
}

# Regression coverage for the existing Gaussian and binary interfaces.
e$X = composition; e$GROUP = ifelse(group == 'low', 'yes', 'no'); e$V4 = TRUE
for(method in c('L1-clr', 'L1-coda', 'L1-plr')){
  e$V1 = method
  check(is.null(e$cdp_check()), 'Binary validation regressed')
  result = e$cdp_analysis()
  check(nrow(result$new_data) == 90 && all(result$new_data[[1]] >= 0 & result$new_data[[1]] <= 1), 'Binary fit regressed')
  unlink(result$graph)
}
rm('GROUP', envir = e)
e$Y = matrix(raw[,1] - raw[,2] + sin(seq_len(90)), ncol = 1, dimnames = list(NULL, 'response'))
for(method in c('L1-clr', 'L1-coda', 'L1-plr')){
  e$V1 = method
  check(is.null(e$cdp_check()), 'Gaussian validation regressed')
  result = e$cdp_analysis()
  check(nrow(result$new_data) == 90 && all(is.finite(result$new_data[[1]])), 'Gaussian fit regressed')
  unlink(result$graph)
}
cat('PASS: multinomial penalties, glmnet agreement, stratified CV, held-out predictions, closure invariance, outputs, and Gaussian/binomial regression.\n')
sys.source(file.path('tools', 'tests', 'test_lasso_clr_glmnet.R'), new.env(parent = globalenv()))
sys.source(file.path('tools', 'tests', 'test_lasso_plr_glmnet.R'), new.env(parent = globalenv()))

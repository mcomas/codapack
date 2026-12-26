# Checks the temporary correction of zCompositions::lrEM.
# Run from the repository root: Rscript --vanilla tools/tests/test_lrem_sweep.R
scripts = 'Rscripts'
run = function(script, ...){
  e = new.env(parent = globalenv())
  sys.source(file.path(scripts, '.cdp_helper_functions.R'), envir = e)
  list2env(list(...), e)
  sys.source(file.path(scripts, script), envir = e)
  stopifnot(is.null(e$cdp_check()))
  capture.output(res <- e$cdp_analysis())
  as.matrix(res$new_data)
}
h = new.env(); sys.source(file.path(scripts, '.cdp_helper_functions.R'), envir = h)

# The corrected sweep gives the coefficients of the conditional distribution
f = h$cdp_correct_lrEM(zCompositions::lrEM)
def = Filter(function(e) is.call(e) && identical(e[[2]], as.name('lm.sweep')), as.list(body(f))[-1])[[1]]
sweep = eval(def[[3]])
set.seed(1); Z = matrix(rnorm(400), 100) %*% matrix(runif(16), 4) + 5
M = colMeans(Z); C = cov(Z); o = c(1, 3); m = c(2, 4)
b = solve(C[o, o], C[o, m]); r = sweep(M, C, o)
stopifnot(all.equal(unname(r$betas), unname(rbind(M[m] - M[o] %*% b, b))),
          all.equal(unname(r$resid), unname(C[m, m] - C[m, o] %*% b)))

# The three dialogs run and keep the observed values
data(montana, package = 'coda.base')
X0 = as.matrix(montana[, c('Cr', 'Cu', 'Hg', 'U', 'V')])
Xna = X0; for(j in 3:5) Xna[sample(nrow(X0), 40), j] = NA
dl = apply(X0, 2, quantile, 0.1)
Xz = X0; for(j in 3:4) Xz[X0[, j] < dl[j], j] = 0
DL = matrix(dl, nrow(X0), 5, byrow = TRUE) * (Xz == 0)
Xb = Xz; Xb[sample(which(rowSums(Xz == 0) == 0), 30), 5] = NA
DLb = matrix(dl, nrow(X0), 5, byrow = TRUE) * (!is.na(Xb) & Xb == 0)
check = function(imp, X){
  ok = !is.na(X) & X > 0
  stopifnot(all(is.finite(imp)), all(imp > 0), isTRUE(all.equal(imp[ok], X[ok])))
}
check(run('cdp_lrnormal_missing.R', X = Xna, V1 = FALSE), Xna)
check(run('cdp_lrnormal_missing.R', X = Xna, V1 = TRUE), Xna)
check(run('cdp_lrnormal_zero_repl.R', X = Xz, DL = DL, V1 = 'complete.obs', V2 = 0.65, V3 = FALSE), Xz)
check(run('cdp_lrnormal_zero_repl_missing.R', X = Xb, DL = DLb, V1 = 'complete.obs', V2 = 0.65, V3 = FALSE), Xb)
cat('OK\n')

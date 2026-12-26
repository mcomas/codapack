cdp_check_compositional = function(X, zero_allowed = FALSE, na_allowed = FALSE){
  cond1 = ncol(X) >= 2
  if(!cond1) return("At least two parts should be selected")
  minX = min(X)
  if(!na_allowed & is.na(minX)){
    ind = which(rowSums(is.na(X)) > 0)
    return(sprintf("Observation %s with missing data", paste(ind, collapse=',')))
  }
  if(na_allowed) minX = min(X, na.rm = TRUE)
  
  cond2 = minX > 0
  if(zero_allowed) cond2 = minX >= 0
  
  if(!cond2 & !zero_allowed) return("All parts should be positive")
  if(!cond2 & zero_allowed) return("No negative parts are allowed")
  
}
cdp_print_sbp = function(sbp, pnames){
  nccol = pmax(3, nchar(pnames))
  text_output = c("Partition:", capture.output({
    cat(sprintf(sprintf("%%%ds", nccol), pnames), "\n")
    cat(apply(matrix(sprintf(sprintf("%%%dd", nccol), sbp), byrow = TRUE, ncol = length(pnames)),
              1,
              paste, collapse=' '), sep='\n')
  }))
}
# Temporary correction of zCompositions::lrEM (error present in version 1.6.2).
# The parameter matrix in lm.sweep() is already swept on the intercept (first
# row and column), so only the observed variables, 2:(q + 1), must be swept.
# zCompositions sweeps 1:(q + 1), which gives wrong regression coefficients.
# 'f' is lrEM or a function of the same package that calls it (lrEMplus);
# returns f using the corrected lrEM. If the wrong call is not found (corrected
# package), nothing changes. The package is not named in the code because
# CoDaPack requires the packages named here in all the analyses.
cdp_correct_lrEM = function(f){
  correct = function(e){
    if(!is.call(e)) return(e)
    if(identical(e, quote(sweep.matrix(A, 1:(q + 1))))) return(quote(sweep.matrix(A, 2:(q + 1))))
    for(i in seq_along(e)) if(is.call(e[[i]])) e[[i]] = correct(e[[i]])
    e
  }
  env = new.env(parent = environment(f))
  env$lrEM = get("lrEM", envir = environment(f))
  body(env$lrEM) = correct(body(env$lrEM))
  body(f) = correct(body(f))
  environment(f) = env
  f
}

cdp_check = function(){
  if(!exists('X')) return("No data has been selected")
  if(!exists('Y') & !exists('GROUP')) return("No response has been selected")

  cond1 = cdp_check_compositional(X)
  if(!is.null(cond1)) return(cond1)

  cond2 = nrow(BasisX) == ncol(X)
  if(!cond2) return("Basis not defined")

  if(exists('GROUP')){
    if(any(is.na(GROUP))) return("The response has missing values")
    if(length(unique(GROUP)) < 2) return("Response must have at least two categories")
  }else{
    if(ncol(Y) < 2) return("Select at least two count variables as response (one per category)")
    if(any(is.na(Y))) return("The response counts have missing values")
    if(any(Y < 0)) return("Response counts must be non-negative")
    if(any(abs(Y - round(Y)) > 1e-8)) return("Response counts must be integers")
    empty = which(rowSums(Y) == 0)
    if(length(empty) > 0) return(sprintf("Observation %s with no counts", paste(empty, collapse=',')))
  }
}
cdp_analysis = function(){
  H = coda.base::coordinates(X, basis = coda.base::sbp_basis(BasisX))
  colnames(H) = paste0('olr.', 1:ncol(H))
  dat = as.data.frame(H)

  # The response is handled as a count matrix N (observations x categories).
  # A categorical response becomes a 0/1 indicator matrix, so that both menu
  # entries share the same models.
  from_groups = exists('GROUP')
  if(from_groups){
    categories = unique(GROUP)
    N = sapply(categories, function(k) as.numeric(GROUP == k))
    N = matrix(N, ncol = length(categories))
  }else{
    categories = colnames(Y)
    N = round(Y)
  }
  colnames(N) = categories
  K = length(categories)

  text_output = cdp_print_sbp(BasisX, colnames(X))
  if(K == 2){
    # Logistic regression for the probability of the second category
    dat$.response = N[, c(2, 1)]
    MODEL = glm(.response ~ ., data = dat, family = 'binomial')
    p = fitted(MODEL)
    PROBS = cbind(1 - p, p)
    text_output = c(text_output, "",
                    sprintf("Logistic regression for the probability of '%s' (reference '%s')",
                            categories[2], categories[1]),
                    capture.output(summary(MODEL)))
    COEFS = as.data.frame(t(coef(MODEL)))
    COEFS = cbind(category = categories[2], COEFS)
  }else{
    # Multinomial logistic regression with the first category as reference
    MODEL = nnet::multinom(N ~ ., data = dat, Hess = TRUE, maxit = 1000, trace = FALSE)
    PROBS = matrix(fitted(MODEL), ncol = K)
    est = coef(MODEL)
    se = summary(MODEL)$standard.errors
    z = est / se
    tab = data.frame(
      category = rep(rownames(est), times = ncol(est)),
      term = rep(colnames(est), each = nrow(est)),
      Estimate = as.vector(est),
      Std.Error = as.vector(se),
      z.value = as.vector(z),
      p.value = as.vector(2 * pnorm(-abs(z))))
    tab = tab[order(match(tab$category, rownames(est))),]
    rownames(tab) = NULL
    text_output = c(text_output, "",
                    sprintf("Multinomial logistic regression (reference category '%s')", categories[1]),
                    "",
                    capture.output(print(tab, digits = 4)),
                    "",
                    sprintf("Residual deviance: %.4f", deviance(MODEL)),
                    sprintf("AIC: %.4f", AIC(MODEL)))
    if(MODEL$convergence != 0) text_output = c(text_output, "Warning: the model did not converge")
    COEFS = cbind(category = rownames(est), as.data.frame(est))
  }
  colnames(PROBS) = categories
  text_output = gsub("[\u2018\u2019]", "'", text_output)

  graphname <- sprintf("%s.svg", tempfile())
  svg(graphname, width = PLOT_WIDTH, height = PLOT_HEIGTH)
  if(K == 2){
    oldpar <- par(oma=c(0,0,3,0), mfrow=c(2,2))
    plot(MODEL, sub.caption = sprintf("%s vs %s", categories[2], categories[1]))
  }else{
    oldpar <- par(mfrow = c(1, K))
    for(k in 1:K){
      if(from_groups){
        boxplot(PROBS[,k] ~ factor(GROUP, levels = categories), ylim = c(0, 1),
                main = categories[k], xlab = 'Observed category', ylab = 'Fitted probability')
      }else{
        plot(N[,k] / rowSums(N), PROBS[,k], xlim = c(0, 1), ylim = c(0, 1),
             main = categories[k], xlab = 'Observed proportion', ylab = 'Fitted probability')
        abline(0, 1, lty = 2)
      }
    }
  }
  par(oldpar)
  dev.off()

  new_data = list()
  if(V1){ # fitted values
    new_data = as.data.frame(PROBS)
    names(new_data) = sprintf("%s.p", categories)
  }

  list(
    'text' = list(text_output),
    'dataframe' = list('coefficients' = COEFS),
    'graph' = graphname,
    'new_data' = new_data
  )
}

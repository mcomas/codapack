cdp_check = function(){
  if(!exists('X')) return("No data has been selected")
  if(!exists('GROUP')) return("No group has been selected")
  if(length(GROUP) != nrow(X) || anyNA(GROUP))
    return("Each observation must have a group")
  if(!exists('V1') || length(V1) != 1L || !is.finite(V1) || V1 <= 0)
    return("The closure constant must be positive and finite")
  cdp_check_compositional(X)
}
cdp_analysis = function(){
  centers = aggregate(log(X), list(group = GROUP), mean)
  centers[,-1] = exp(centers[,-1])
  centers[,-1] = V1 * centers[,-1] / rowSums(centers[,-1])
  list(text = capture.output(print(centers, digits = 4)),
       dataframe = list(centers = centers),
       graph = list(),
       new_data = list())
}

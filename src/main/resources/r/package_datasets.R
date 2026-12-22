# Evaluated in a local environment; package data never enter .GlobalEnv.
cdp_dataset <- function(package, name) {
  env <- new.env(parent = baseenv())
  utils::data(list = name, package = package, envir = env)
  if (!exists(name, envir = env, inherits = FALSE)) stop("Dataset not found: ", name)
  x <- get(name, envir = env, inherits = FALSE)
  if (!is.data.frame(x) && !is.matrix(x)) stop("Dataset is not a table or matrix: ", name)
  d <- as.data.frame(x, optional = TRUE)
  if (!ncol(d) || !nrow(d)) stop("The dataset is empty")
  if (is.null(names(d))) names(d) <- paste0("V", seq_len(ncol(d)))
  if (length(names(d)) != ncol(d) || anyNA(names(d)) || any(!nzchar(names(d))) || anyDuplicated(names(d)))
    stop("The dataset needs unique, nonempty column names")
  dl <- NULL
  if (package == "zCompositions" && name == "Water") {
    utils::data(list = "mdl", package = package, envir = env)
    dl <- get("mdl", envir = env, inherits = FALSE)
    if (!is.matrix(dl) || !is.numeric(dl) || !identical(dim(dl), dim(d)) ||
        any(!is.finite(dl)) || any(dl < 0) ||
        !all(vapply(d, is.numeric, logical(1))) || anyNA(d) ||
        !identical(unname(dl > 0), unname(as.matrix(d) == 0)))
      stop("Water and mdl do not have matching observations and detection limits")
    if (!is.null(colnames(dl)) && !identical(colnames(dl), names(d)))
      stop("Water and mdl have different column names")
    if (!is.null(rownames(dl)) && !identical(rownames(dl), rownames(d)))
      stop("Water and mdl have different row names")
  }
  # Retain meaningful observation labels as a categorical column.
  labels <- rownames(d)
  if (!is.null(labels) && !identical(labels, as.character(seq_len(nrow(d))))) {
    label_name <- ".row_names"
    while (label_name %in% names(d)) label_name <- paste0(label_name, "_")
    d[[label_name]] <- labels
    if (!is.null(dl)) dl <- cbind(dl, 0)
  }
  list(data = d, limits = dl)
}

cdp_catalog <- function(package) {
  index <- utils::data(package = package)$results
  if (is.null(index)) return(list())
  index <- index[order(index[, "Item"]), , drop = FALSE]
  lapply(seq_len(nrow(index)), function(i) {
    name <- index[i, "Item"]
    bundle <- cdp_dataset(package, name)
    list(name = name, title = index[i, "Title"],
         rows = nrow(bundle$data), columns = ncol(bundle$data))
  })
}

cdp_import <- function(package, name) {
  bundle <- cdp_dataset(package, name)
  d <- bundle$data
  lapply(seq_along(d), function(i) {
    value <- d[[i]]
    if (!is.null(dim(value)) ||
        !(is.numeric(value) || is.character(value) || is.factor(value) || is.logical(value)))
      stop("Unsupported column type: ", names(d)[i])
    numeric <- is.numeric(value)
    list(name = names(d)[i], numeric = as.integer(numeric),
         values = if (numeric) as.double(value) else as.character(value),
         missing = as.integer(is.na(value)),
         limits = if (is.null(bundle$limits)) NULL else as.double(bundle$limits[, i]))
  })
}

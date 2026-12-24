# Evaluate user calculations without installing aliases or columns in .GlobalEnv.
cdp_calculate_variables <- function(columns, source_names, expression, output_names, rows) {
  if (!length(output_names) || anyNA(output_names) || any(!nzchar(output_names)))
    stop("Enter a name for every output variable, separated by commas.")
  if (anyDuplicated(output_names)) stop("Output variable names must be unique.")
  if (any(make.names(output_names) != output_names))
    stop("Output names must be valid R variable names (for example ratio or group_label).")
  if (length(rows) != 1L || is.na(rows) || rows < 1L)
    stop("The table has no rows.")
  if (!length(columns) || length(columns) != length(source_names) || anyDuplicated(source_names))
    stop("Select at least one variable, without duplicates.")

  inputs <- lapply(columns, function(value) {
    if (length(value) > rows) stop("The source table changed. Reopen the calculation.")
    if (is.numeric(value)) {
      value[is.nan(value)] <- NA_real_
    } else {
      value[value == "na" & !is.na(value)] <- NA_character_
    }
    # Short columns retain their row positions; they are padded, never recycled.
    value[seq_len(rows)]
  })
  names(inputs) <- source_names
  # Match the parser's symbol encoding, including in non-UTF-8 locales.
  bindings <- inputs
  names(bindings) <- vapply(source_names, function(name) {
    escaped <- gsub("\\", "\\\\", name, fixed = TRUE)
    escaped <- gsub("`", "\\`", escaped, fixed = TRUE)
    as.character(parse(text = paste0("`", escaped, "`"), encoding = "UTF-8")[[1L]])
  }, character(1))
  scope <- list2env(bindings, parent = parent.env(globalenv()))
  for (i in seq_along(inputs)) assign(paste0("x", i), inputs[[i]], envir = scope)
  # 'data' and positional aliases take precedence over colliding column names.
  assign("data", as.data.frame(inputs, check.names = FALSE, stringsAsFactors = FALSE), envir = scope)
  result <- eval(parse(text = expression, keep.source = FALSE, encoding = "UTF-8"), envir = scope)

  if (is.data.frame(result)) {
    result <- unname(as.list(result))
  } else if (is.list(result) && !is.object(result)) {
    result <- unname(result)
  } else {
    result <- list(result)
  }
  if (!length(result)) stop("The expression returned no variables.")
  if (length(result) != length(output_names))
    stop(sprintf("The expression returned %d variables, but the names field contains %d names.",
                 length(result), length(output_names)))

  # Validate and normalize every column before Java imports any of them.
  lapply(seq_along(result), function(i) {
    value <- result[[i]]
    if (!is.null(dim(value)) || is.list(value) || is.complex(value) ||
        (is.object(value) && !is.factor(value) && !inherits(value, "AsIs")) ||
        !(is.numeric(value) || is.character(value) || is.factor(value) || is.logical(value)))
      stop(sprintf("Output %d must be a numeric, text, factor or logical vector; convert matrices to data.frame explicitly.", i))
    if (!(length(value) %in% c(1L, rows)))
      stop(sprintf("Output %d has %d values; expected %d rows or a single constant.", i, length(value), rows))
    if (length(value) == 1L) value <- rep(value, rows)
    numeric <- is.numeric(value)
    list(numeric = as.integer(numeric),
         values = if (numeric) as.double(value) else as.character(value),
         missing = as.integer(is.na(value)))
  })
}

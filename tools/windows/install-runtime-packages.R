args <- commandArgs(trailingOnly = TRUE)
stopifnot(length(args) == 1L)
LIB <- normalizePath(args[1], winslash = "/", mustWork = FALSE)
dir.create(LIB, recursive = TRUE, showWarnings = FALSE)
# Only this library and the R installation will be bundled; do not rely on CI's user/site libraries.
.libPaths(c(LIB, .Library), include.site = FALSE)
TYPE <- "binary"
source("install_packages.R")
for (package in required_packages) {
  if (!requireNamespace(package, quietly = TRUE)) stop("Unable to load bundled package: ", package)
}
if (!requireNamespace("jsonlite", quietly = TRUE))
  install.packages("jsonlite", repos = R_repo, type = TYPE, lib = LIB)
requirements <- jsonlite::fromJSON("update-requirements.json")
if (getRversion() < package_version(requirements$minR)) stop("R is older than update-requirements.json")
for (package in names(requirements$packages)) {
  if (utils::packageVersion(package) < package_version(requirements$packages[[package]]))
    stop("Package is older than update-requirements.json: ", package)
}
writeLines(c(paste("R", getRversion()), vapply(required_packages, function(p)
  paste(p, utils::packageVersion(p)), character(1))), file.path(dirname(LIB), "runtime-versions.txt"))

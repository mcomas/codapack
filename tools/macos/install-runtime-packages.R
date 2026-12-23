args <- commandArgs(trailingOnly = TRUE)
stopifnot(length(args) == 3L)
LIB <- normalizePath(args[1], mustWork = TRUE)
project <- normalizePath(args[2], mustWork = TRUE)
validate_only <- args[3] == "validate"
.libPaths(c(LIB, .Library), include.site = FALSE)
options(timeout = 300)
lock <- read.csv(file.path(project, "tools/macos/packages.csv"), stringsAsFactors = FALSE)
if (!validate_only) {
  downloads <- file.path(project, "target/macos-sources")
  dir.create(downloads, recursive = TRUE, showWarnings = FALSE)
  for (i in seq_len(nrow(lock))) {
    package <- lock$package[i]
    version <- lock$version[i]
    installed <- tryCatch(packageVersion(package), error = function(e) NULL)
    same_version <- !is.null(installed) && installed == package_version(version)
    # The 2.03.11 DMG lacks Rcpp/include/Rcpp/r, required by RcppEigen.
    repair_headers <- package == "Rcpp" && same_version &&
      !file.exists(file.path(LIB, "Rcpp/include/Rcpp/r/check_r_headers.h"))
    if (same_version && !repair_headers) next
    filename <- paste0(package, "_", version, ".tar.gz")
    archive <- file.path(downloads, filename)
    urls <- c(paste0("https://cloud.r-project.org/src/contrib/", filename),
              paste0("https://cloud.r-project.org/src/contrib/Archive/", package, "/", filename))
    ok <- FALSE
    for (url in urls) {
      status <- tryCatch(suppressWarnings(download.file(url, archive, method = "curl", extra = "--fail --location --retry 3", quiet = FALSE)), error = function(e) 1L)
      if (identical(status, 0L)) { ok <- TRUE; break }
    }
    if (!ok) stop("Unable to download pinned package: ", package)
    actual <- strsplit(system2("/usr/bin/shasum", c("-a", "256", shQuote(archive)), stdout = TRUE), "[[:space:]]+")[[1]][1]
    if (!identical(actual, lock$sha256[i])) stop("Source checksum mismatch: ", package)
    if (repair_headers) {
      headers <- "Rcpp/inst/include/Rcpp/r"
      untar(archive, files = headers, exdir = downloads)
      stopifnot(file.copy(file.path(downloads, headers), file.path(LIB, "Rcpp/include/Rcpp"),
                          recursive = TRUE, overwrite = TRUE),
                file.exists(file.path(LIB, "Rcpp/include/Rcpp/r/check_r_headers.h")))
      next
    }
    install.packages(archive, repos = NULL, type = "source", lib = LIB, Ncpus = 1L)
    if (packageVersion(package) != package_version(version)) stop("Package installation failed: ", package)
  }
}
requirements <- jsonlite::fromJSON(file.path(project, "update-requirements.json"))
if (getRversion() < package_version(requirements$minR)) stop("Bundled R is too old")
for (package in names(requirements$packages)) {
  if (!requireNamespace(package, quietly = TRUE)) stop("Cannot load required package: ", package)
  if (packageVersion(package) < package_version(requirements$packages[[package]])) stop("Bundled package is too old: ", package)
}
# Exercise the newly compiled numerical code, not just package discovery.
x <- matrix(sin(seq_len(200)), nrow = 25)
fit <- glmnet::glmnet(x, cos(seq_len(25)), lambda = 0.1)
stopifnot(all(is.finite(as.matrix(coef(fit)))))
versions <- c(paste("R", getRversion()), "Architecture: arm64; minimum macOS: 15.0",
              "Legacy runtime: CoDaPack 2.03.11 ARM; gfortran 14.2.0",
              vapply(names(requirements$packages), function(p) paste(p, packageVersion(p)), character(1)))
if (!validate_only) writeLines(versions, file.path(dirname(LIB), "runtime-versions.txt"))
cat(paste(versions, collapse = "\n"), "\n")
message("PASS: all bundled R packages load; compiled glmnet numerical smoke test passed.")

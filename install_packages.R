# Installs the R packages CoDaPack needs into LIB (default: Rlibraries).
# Packages that are already available are skipped.
# RPackagesTest checks that this list covers every package used by the R
# scripts referenced from codapack_structure.yaml.
#
# Usage: Rscript install_packages.R
#        Rscript -e "TYPE = 'binary'; source('install_packages.R')"

R_repo = 'https://cloud.r-project.org'

if(!exists('TYPE')) TYPE = 'source'
if(!exists('LIB')) LIB = 'Rlibraries'
dir.create(LIB, showWarnings = FALSE, recursive = TRUE)

required_packages = c(
  'rJava',          # JRI bridge between Java and R
  'coda.base',
  'zCompositions',
  'fpc',
  'cluster',
  'mclust',
  'glmnet',
  'Matrix',         # Sparse pairwise design for L1-clr
  'MASS',
  'nnet',
  'knitr'
)

is_installed = function(pname){
  nzchar(system.file(package = pname, lib.loc = c(LIB, .libPaths())))
}

missing_packages = required_packages[!vapply(required_packages, is_installed, logical(1))]
if(length(missing_packages) > 0){
  install.packages(missing_packages, repos = R_repo, type = TYPE,
                   dependencies = c("Depends", "Imports", "LinkingTo"), lib = LIB)
}
still_missing = required_packages[!vapply(required_packages, is_installed, logical(1))]
if(length(still_missing) > 0){
  stop("Could not install: ", paste(still_missing, collapse = ", "))
}
message("All CoDaPack R packages are installed.")

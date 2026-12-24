# CoDaPack

[![DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.25392018.svg)](https://doi.org/10.5281/zenodo.25392018)

CoDaPack is a stand-alone application for compositional data analysis, developed
by the Girona Compositional Data Group. It provides a graphical interface for
working with data, running analyses and exploring textual and graphical results
on Windows, macOS and Linux.

## Run from source

Requirements: **JDK 25**, **Maven** (verified with 3.9.12), and **R** with
`rJava` and JRI support. Install the R packages and start the application from
the project directory:

```sh
Rscript install_packages.R
./run-codapack
```

A graphical desktop session is required. The launcher detects R and JRI and
preserves the user's R library paths.

## Build and test

```sh
mvn package
mvn test
```

Build artifacts are written to `target/`. Tests do not require R or a display.
The project can also be imported into an IDE as a Maven project.

## Documentation

- [Windows installer](docs/windows-installer.md)
- [macOS installer](docs/macos-installer.md)
- [Updates and server preparation](docs/updating.md)
- [User methods and extensions](src/main/resources/user-extensions/README.md)

## Citation

If you use CoDaPack, please cite:

Comas-Cufí, M. and Thió-Henestrosa, S. (2011). CoDaPack 2.0: a stand-alone,
multi-platform compositional software. In J.J. Egozcue, R. Tolosana-Delgado
and M.I. Ortego (Eds.), CoDaWork'11: 4th International Workshop on
Compositional Data Analysis. Sant Feliu de Guíxols, Spain.

GitHub's **Cite this repository** provides the reference in several formats.
Software releases are available on [Zenodo](https://doi.org/10.5281/zenodo.25392018).

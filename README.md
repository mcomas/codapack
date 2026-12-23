# CoDaPack

[![DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.25392018.svg)](https://doi.org/10.5281/zenodo.25392018)

Historically CoDaPack 3D was intended to be a package of Compositional 
Data with an easy and intuitive way of use. For this reason from the 
beginning it has been associated with Excel, software known and used 
for many people. However, over the years different versions of Excel 
and Windows have been appeared and CoDaPack has had to be adapted to 
these new versions due to some incompatibilities.

For this reason and also because of CoDaPack only worked with Excel under 
windows; the Girona Compositional Data Group decided to implement a new 
software with at least the same capabilities and the same profile of users 
but independent of any other software.

The new CoDaPack has three different areas: the variables area, the data 
area and the results area which has a textual output window and independent 
graphical output. Also it is expected to work at least under Unix, Window 
and MacOS operating systems.

# CoDaPack building 

This checkout requires **JDK 25** (including `javac`) and **Maven 3.9.12** (the verified version). The Java version is configured in `pom.xml`; Maven 4 is not required.

On Ubuntu, install the build tools with `sudo apt install openjdk-25-jdk maven`.
Run the application from this directory with `./run-codapack`.
The launcher also detects local tools in `.tools/usr/lib/jvm/java-25-openjdk-amd64`
and `.tools/apache-maven-3.9.12`. `JDK_25_HOME` and the legacy `MAVEN_4_HOME`
variable can override these locations.

R integration requires R, `rJava` with JRI support, and the packages listed in
`install_packages.R` (install them with `Rscript install_packages.R`). If an
analysis needs a package that is missing, CoDaPack names it and shows the
`install.packages()` command. The launcher detects R and JRI and retains the
user's R library paths. A graphical desktop session is required.

Each R-based analysis dialog has an **R code** button that shows a
self-contained R script reproducing the analysis with the current selection.

Run the tests with `mvn test`; they do not need R or a display.

## Internet updates (2.04.1)

Packaged installations can check **Help > Check for updates...** or enable the
background startup check in **Configuration**. Updates from imae.udg.edu are
signed, checked for Java/R compatibility and activated as complete versions in
private user storage. An external updater restarts the program with a recovery
workspace; failed startup returns to the previous version. Save output and plot
windows before updating. Older installations first need a full installer.

Maintainers: [update and server preparation guide](docs/updating.md).
`imae_server/` contains the public deployment scaffold.
`tools/prepare-imae-server` fills it with generated release files, which stay
ignored by Git.
`tools/publish-imae-server` publishes prepared updates through SSH/rsync using
the ignored local `.imae-deploy.json`; a generic configuration example is provided.
The release signing private key must stay outside the source and server trees.

## Example datasets (2.04.1)

Use **File > Import > R package datasets...** to browse the datasets installed
with **coda.base** and **zCompositions**. The dialog shows their descriptions
and dimensions; choose a dataset and a table name, then click **Import**.
The catalog is read when the dialog opens. R packages are not attached and
existing analysis inputs and results in R are preserved.

**Water (+ mdl)** imports the Water measurements together with their individual
detection limits from mdl. Its censored zeros appear as `0 [limit]` and the
limits are supplied automatically to analyses through `DL`. The loader checks
that the limits correspond to the measurements before importing either.
The separate **mdl** entry imports just the limit matrix as an ordinary table.
Numeric values, categorical labels and missing values retain the application's
usual representation. Meaningful R row names are kept in a `.row_names`
categorical column (with a unique name if needed); unnamed matrix columns
receive names V1, V2, etc. No closure or zero replacement is performed on import.
Rename the destination table to import a dataset more than once. R must be
available, and any running R analysis must finish before opening this dialog.

## User methods (2.04.1)

In **Configuration**, choose an extensions folder and click **Apply**. A new
or empty folder receives `menu.yaml`, `Rscripts/cdp_group_center.R`,
`Help/cdp_group_center.yaml` and a README with a working group-centre example.
The folder is remembered separately from the installed application. Existing
files are never overwritten; a nonempty folder must already have `menu.yaml`.

Edit these files and click **Reload extensions**. The user YAML has the root
`CoDaPack Menu:` and may define a new menu such as `User method`, or extend
an existing path such as `Data > Transformation`. Matching branches are merged
recursively and installed methods remain intact. Each user method receives a
visible ` [user]` suffix and an internal `user:` ID prefix automatically.

Invalid definitions leave the currently loaded menus in place. Invalid user
files at startup are skipped so the installed menus remain available. Reloading
replaces the previous user entries; leaving the folder blank and applying
removes them. Wait for any running R analysis to finish before reloading. User methods
use the installed shared R helpers and support the **R code** export button.
See [the template guide](src/main/resources/user-extensions/README.md) for the
schema and an example inside an existing submenu.

This mechanism is included in version 2.04.1, pending archival release. The
existing version DOI identifies the earlier archived 2.03.11 release.

## Command line steps to build CoDaPack

Clone codapack from Github and move into codapack's folder

```{r}
git clone http://github.com/mcomas/codapack.git
cd codapack
```
`codapack` is packaged as a Maven project and can be imported to any IDE: Netbeans, Eclipse or IntelliJ IDEA. To build CoDaPack from the command line just execute

```
mvn package
```

Maven creates the application JAR with its dependencies and a standalone updater
JAR in `target/`. Windows executables and macOS disk images are built separately
with the platform packaging scripts. See the [Windows installer guide](docs/windows-installer.md)
for the automated GitHub Actions build and local Windows commands.
The [macOS installer guide](docs/macos-installer.md) covers the Apple Silicon
workflow, which reuses the legacy bundled R environment.

## Citation

If you use CoDaPack, please cite it (GitHub's "Cite this repository" gives
the reference in several formats, from `CITATION.cff`):

Comas-Cufí, M. and Thió-Henestrosa, S. (2011). CoDaPack 2.0: a stand-alone,
multi-platform compositional software. In J.J. Egozcue, R. Tolosana-Delgado
and M.I. Ortego (Eds.), CoDaWork'11: 4th International Workshop on
Compositional Data Analysis. Sant Feliu de Guíxols, Spain.

To cite a specific version of the software, use its Zenodo DOI. The DOI
[10.5281/zenodo.25392018](https://doi.org/10.5281/zenodo.25392018) refers to
all versions (it resolves to the latest one); version 2.03.11 is
[10.5281/zenodo.25392022](https://doi.org/10.5281/zenodo.25392022).

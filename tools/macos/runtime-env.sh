#!/usr/bin/env bash
# Source after setting CODAPACK_APP. R contains absolute paths into this app.
export R_HOME="$CODAPACK_APP/Contents/R_internal/lib/R"
export R_LIBS="$CODAPACK_APP/Contents/Rlibraries"
export R_LIBS_USER="$R_LIBS"
export R_LIBS_SITE=''
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$R_HOME/bin:$CODAPACK_APP/Contents/gfortran/bin:$CODAPACK_APP/Contents/local_libs/bin:$PATH"
export DYLD_FALLBACK_LIBRARY_PATH="$R_HOME/lib:$R_LIBS/rJava/jri:${JAVA_HOME:+$JAVA_HOME/lib/server:}$CODAPACK_APP/Contents/local_libs/lib:$CODAPACK_APP/Contents/gfortran/lib/gcc/aarch64-apple-darwin20.0/14.2.0"

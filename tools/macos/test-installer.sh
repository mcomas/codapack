#!/usr/bin/env bash
set -euo pipefail
project="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$project"
export CODAPACK_APP=/Applications/CoDaPack.app
[[ -f "$CODAPACK_APP/Contents/.codapack-build-stage" && $(cat "$CODAPACK_APP/Contents/.codapack-build-stage") == "$project" ]] || { echo 'Refusing to replace an application not created by this build.' >&2; exit 1; }
version="$(python3 -c 'import xml.etree.ElementTree as E; print(E.parse("pom.xml").findtext("{*}version"))')"
evidence="$project/target/macos-test"
mkdir -p "$evidence"
original="$project/target/macos-before-install.app"
[[ ! -e "$original" ]] || { echo 'Previous test backup exists.' >&2; exit 1; }
mv "$CODAPACK_APP" "$original"
mount="$(mktemp -d "${TMPDIR:-/tmp}/codapack-test.XXXXXX")"
trap 'hdiutil detach "$mount" >/dev/null 2>&1 || true; rmdir "$mount" 2>/dev/null || true' EXIT
hdiutil attach -readonly -nobrowse -mountpoint "$mount" "target/macos-dist/CoDaPack-$version-macos-aarch64.dmg"
ditto "$mount/CoDaPack.app" "$CODAPACK_APP"
hdiutil detach "$mount"
rmdir "$mount"
trap - EXIT
export JAVA_HOME="$CODAPACK_APP/Contents/Java"
source tools/macos/runtime-env.sh
export CDP_WORKING_DIR="$evidence/profile"
export CDP_RESOURCES="$CODAPACK_APP/Contents/MacOS"
export CDP_R_SCRIPTS="$CDP_RESOURCES/Rscripts"
"$R_HOME/bin/Rscript" --vanilla tools/tests/test_lasso_multinomial.R "$CDP_R_SCRIPTS" 2>&1 | tee "$evidence/lasso-multinomial.log"
mkdir -p "$CDP_WORKING_DIR"
# Finder can start embedded R in the C locale. Use the same source encoding as JRI.
LC_ALL=C "$R_HOME/bin/Rscript" --vanilla -e '
  options(warn = 2)
  scripts <- list.files(Sys.getenv("CDP_R_SCRIPTS"), pattern = "[.]R$", all.files = TRUE, full.names = TRUE)
  stopifnot("cdp_classification_coda_explanatory.R" %in% basename(scripts))
  for (script in scripts) {
    input <- file(script, open = "r", encoding = "UTF-8")
    tryCatch(parse(file = input), finally = close(input))
  }
'
"$R_HOME/bin/Rscript" --vanilla tools/macos/install-runtime-packages.R "$R_LIBS" "$project" validate 2>&1 | tee "$evidence/r-packages.log"
"$JAVA_HOME/bin/java" --enable-native-access=ALL-UNNAMED -Dprism.order=sw \
    "-Djava.library.path=$R_LIBS/rJava/jri:$R_HOME/lib" \
    -cp "$project/target/test-classes:$CDP_RESOURCES/target/CoDaPack-$version-jar-with-dependencies.jar" \
    coda.gui.PackageDatasetsGuiSmoke "$CDP_RESOURCES" "$evidence" 2>&1 | tee "$evidence/r-integration.log"
# Test the real bundle executable, its environment setup and stable bootstrap.
python3 - "$CODAPACK_APP" "$evidence" "$version" <<'PYCODE'
import sys,pathlib,subprocess,os,time,signal
app=pathlib.Path(sys.argv[1]);evidence=pathlib.Path(sys.argv[2]);version=sys.argv[3]
for mode in ['executable','finder']:
 ready=evidence/('ready-'+mode+'.txt');ready.unlink(missing_ok=True)
 options='-Dcodapack.update.expected='+version+' "-Dcodapack.update.ready='+str(ready)+'" -Dprism.order=sw'
 env=os.environ.copy();env['JAVA_TOOL_OPTIONS']=options
 logfile=evidence/('launcher-'+mode+'.log')
 command=[str(app/'Contents/MacOS/CoDaPack')]
 if mode=='finder':
  command=['/usr/bin/open','-n','-W','--env','JAVA_TOOL_OPTIONS='+options,'--stdout',str(logfile),'--stderr',str(logfile),str(app)]
 with logfile.open('w') as log:
  p=subprocess.Popen(command,env=env,stdout=log,stderr=subprocess.STDOUT)
  try:
   end=time.monotonic()+90
   while time.monotonic()<end:
    if ready.exists() and ready.read_text()==version:break
    if p.poll() is not None:raise RuntimeError('Installed '+mode+' launcher exited: '+str(p.returncode))
    time.sleep(.25)
   else:raise RuntimeError('Installed '+mode+' bundle did not acknowledge startup')
   print('PASS: installed macOS '+mode+' launch, menus, R/JRI and bootstrap version '+version,flush=True)
  finally:
   # Stop only this bundle's JVM, including when LaunchServices owns its process.
   listing=subprocess.check_output(['/bin/ps','-axo','pid=,command='],text=True)
   for line in listing.splitlines():
    row=line.strip().split(None,1)
    if len(row)==2 and row[1].startswith(str(app/'Contents/Java/bin/java')+' '):
     try:os.kill(int(row[0]),signal.SIGTERM)
     except ProcessLookupError:pass
   try:p.wait(timeout=10)
   except subprocess.TimeoutExpired:p.kill();p.wait()
PYCODE

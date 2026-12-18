#!/bin/sh
# Compiles the packing code (Zipper.java and FileExclusions.java from src/) together with
# tests/ZipperLinkTest.java and runs the link test. Needs a JDK 17 or later and the Eclipse bundle
# org.eclipse.equinox.common, which holds IProgressMonitor:
#
#   ECLIPSE_HOME=/folder/that/holds/plugins tests/run_link_test.sh
#   EQUINOX_COMMON_JAR=/path/to/org.eclipse.equinox.common_x.y.z.jar tests/run_link_test.sh
#
# The logger class is taken from the built plug-in jar in plugins/.
set -eu

ROOT="$(cd "$(dirname "$0")/.." && pwd)"

JAR="${EQUINOX_COMMON_JAR:-}"
if [ -z "$JAR" ] && [ -n "${ECLIPSE_HOME:-}" ]; then
  JAR="$(ls "$ECLIPSE_HOME"/plugins/org.eclipse.equinox.common_*.jar 2>/dev/null | head -n 1)"
fi
if [ -z "$JAR" ] || [ ! -f "$JAR" ]; then
  echo "Set ECLIPSE_HOME to an Eclipse installation or EQUINOX_COMMON_JAR to the org.eclipse.equinox.common jar." >&2
  exit 2
fi
PLUGIN_JAR="$(ls "$ROOT"/plugins/com.offensive360.sastplugin_*.jar | head -n 1)"

SEP=":"
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) SEP=";" ;;
esac

# Compiled classes go to a fixed folder in the temp directory; each run overwrites them.
OUT="${TMPDIR:-/tmp}/o360-zipper-link-test-classes"
mkdir -p "$OUT"

javac -d "$OUT" -cp "$JAR$SEP$PLUGIN_JAR" \
  "$ROOT/src/com/o360/sastplugin/scanners/Zipper.java" \
  "$ROOT/src/com/o360/sastplugin/scanners/FileExclusions.java" \
  "$ROOT/tests/ZipperLinkTest.java"
java -cp "$OUT$SEP$JAR$SEP$PLUGIN_JAR" ZipperLinkTest

#!/usr/bin/env bash
# Spike 8: Startet den Dedicated Server der Mod, laesst den Vanilla-Probe-Client beitreten und stoppt den Server.
# Aufruf: tools/vanilla-probe/run_probe.sh plain|control
# Voraussetzung: JAVA_HOME zeigt auf JDK 25, mod/run/eula.txt und mod/run/server.properties (online-mode=false) existieren.
set -u
MODE="${1:-plain}"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
LOG="${PROBE_LOG:-/tmp/probe-server-$MODE.log}"
cd "$ROOT" || exit 2
rm -rf mod/run/spike-world
./gradlew :mod:runServer "-Pspike8=$MODE" --console=plain > "$LOG" 2>&1 &
for _ in $(seq 1 120); do
	if grep -q 'Done (' "$LOG" 2>/dev/null; then break; fi
	if grep -q 'BUILD FAILED' "$LOG" 2>/dev/null; then echo "Server-Build fehlgeschlagen"; tail -20 "$LOG"; exit 2; fi
	sleep 1
done
grep -q 'Done (' "$LOG" || { echo "Server nicht rechtzeitig gestartet"; tail -20 "$LOG"; pkill -f devlaunchinjector; exit 2; }
echo "--- Server bereit, Modus: $MODE"
grep -h '\[spike8\]' "$LOG"
python3 -I "$ROOT/tools/vanilla-probe/vanilla_probe.py" 127.0.0.1 25565
STATUS=$?
pkill -f devlaunchinjector
sleep 3
echo "--- Server-Log (Zeilen zum Beitritt):"
grep -hE 'VanillaProbe|requires Fabric|incompatible|disconnect|Disconnect' "$LOG" | head -8
exit $STATUS

# Vanilla probe

Checks whether a server lets through a client that only speaks the vanilla protocol (spike 8).

```sh
export JAVA_HOME=/path/to/jdk25
tools/vanilla-probe/run_probe.sh plain     # expected: join OK
tools/vanilla-probe/run_probe.sh control   # positive control: expected rejection
```

Requirements: `mod/run/eula.txt` with `eula=true`, `mod/run/server.properties` with `online-mode=false`, `white-list=false`, `level-type=plannedworld\:planned`.
The client is not a complete Minecraft client. It counts chunk packets and does not read them. The packet IDs apply to 26.3 and have to be determined again for a new version.

Optional: further arguments after host and port are names (for example `plannedworld:test_meadow`). The client looks for them in the registry packets of the configuration phase and names the registry:

```sh
python3 -I tools/vanilla-probe/vanilla_probe.py 127.0.0.1 25565 plannedworld:test_meadow
```

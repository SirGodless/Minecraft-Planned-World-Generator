# World-Render

Zeichnet eine Draufsicht aus den Regionsdateien einer erzeugten Welt (Oberflächenblock, Hangschattierung). Nur Python mit `numpy` und `Pillow`.

```
python3 -I render_world.py <region-Ordner> <X0> <Z0> <Kantenlaenge> <out.png>
```

`X0`, `Z0` sind Minecraft-Blockkoordinaten der Nordwestecke des Ausschnitts. Die Chunks müssen vorher erzeugt und gespeichert sein
(am Server zum Beispiel `forceload add ...` und `save-all flush`). Annahmen: Dimensionshöhe 384 (Heightmap mit 9 Bit), Farben fest pro Blockname (keine Biomfärbung).

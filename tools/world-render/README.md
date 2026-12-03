# World render

Draws a top view from the region files of a generated world (surface block, slope shading). Plain Python with `numpy` and `Pillow`.

```
python3 -I render_world.py <region folder> <X0> <Z0> <edge length> <out.png>
```

`X0`, `Z0` are Minecraft block coordinates of the north-west corner of the section. The chunks must have been generated and saved beforehand
(on the server for example `forceload add ...` and `save-all flush`). Assumptions: dimension height 384 (heightmap with 9 bits), fixed colors per block name (no biome tinting).

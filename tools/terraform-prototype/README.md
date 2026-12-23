# Terraforming prototype

A browser sketch of the terraforming pass of the design document (`docs/entwurf-v2.md`, section 41): a flat continent is filled
with plots (seeds that compete for land), every plot gets a terraform feature (mountain range on a path with peaks and a
width per compass direction, hill, plateau, default plain), and the coast is a feature of its own (beach or cliff). The page
computes the terrain in the browser (`terrain.js`) and shows it in 3D (`app.js`, three.js from a CDN).

**This is not the Java code.** It is a sketch to look at the idea before it is built (the same role as the earlier prototypes of
the continents). Numbers and formulas are free to change. What is shown, in terms of the design:

- 41.3 seeds and competition: a cell belongs to the feature that reaches it first (distance relative to its reach, divided by its
  growth rate); small features only get seeds outside the territory of the big ones.
- 41.11 stage 1: a path as the seed, peaks as bumps along the axis, flank width per direction (north, east, south, west,
  interpolated; small means steep).
- 41.5 coast: beach or cliff along the whole coast, chosen from low frequency noise, the share is a slider.

Open `index.html` through any static web server (it loads `three.min.js` from jsDelivr). `node -e "require('./terrain.js').generate({seed:7})"`
runs the computation without a browser.

// Prototype of the terraforming pass (design doc, section 41). Pure computation, no DOM, no three.js.
// A flat continent is filled with plots (seeds that grow in competition); every plot gets a terraform
// feature (mountain range on a path, hill, plateau, default plain); the coast form (beach or cliff) is
// a feature of its own. This is NOT the Java code: it is a sketch to look at the idea before it is built.
(function (root) {
	'use strict';

	function mulberry32(a) {
		return function () {
			a |= 0; a = (a + 0x6D2B79F5) | 0;
			let t = Math.imul(a ^ (a >>> 15), 1 | a);
			t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
			return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
		};
	}

	function hash2(ix, iz, seed) {
		let h = Math.imul(ix, 374761393) ^ Math.imul(iz, 668265263) ^ Math.imul(seed, 2147483647);
		h = Math.imul(h ^ (h >>> 13), 1274126177);
		return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
	}

	function smoothstep(a, b, x) {
		const t = Math.min(1, Math.max(0, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	function valueNoise(x, z, seed) {
		const ix = Math.floor(x), iz = Math.floor(z);
		const fx = x - ix, fz = z - iz;
		const sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
		const a = hash2(ix, iz, seed), b = hash2(ix + 1, iz, seed);
		const c = hash2(ix, iz + 1, seed), d = hash2(ix + 1, iz + 1, seed);
		return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sz;
	}

	function fbm(x, z, seed, octaves) {
		let sum = 0, amp = 0.5, norm = 0, f = 1;
		for (let o = 0; o < octaves; o++) {
			sum += amp * valueNoise(x * f, z * f, seed + o * 101);
			norm += amp; amp *= 0.5; f *= 2;
		}
		return sum / norm;
	}

	// Squared euclidean distance (in cells) from every cell to the nearest cell with feature[i] != 0.
	function edt2(feature, n) {
		const INF = 1e20;
		const g = new Float64Array(n * n);
		for (let i = 0; i < n * n; i++) g[i] = feature[i] ? 0 : INF;
		const f = new Float64Array(n), d = new Float64Array(n), v = new Int32Array(n), z = new Float64Array(n + 1);
		function pass(line) {
			let k = 0; v[0] = 0; z[0] = -INF; z[1] = INF;
			for (let q = 1; q < n; q++) {
				let s;
				for (;;) {
					const p = v[k];
					s = ((line[q] + q * q) - (line[p] + p * p)) / (2 * q - 2 * p);
					if (s <= z[k]) { k--; if (k < 0) { k = 0; break; } } else break;
				}
				if (s <= z[k]) { v[k] = q; z[k] = -INF; z[k + 1] = INF; }
				else { k++; v[k] = q; z[k] = s; z[k + 1] = INF; }
			}
			k = 0;
			for (let q = 0; q < n; q++) {
				while (z[k + 1] < q) k++;
				const p = v[k];
				d[q] = (q - p) * (q - p) + line[p];
			}
		}
		for (let x = 0; x < n; x++) {
			for (let y = 0; y < n; y++) f[y] = g[y * n + x];
			pass(f);
			for (let y = 0; y < n; y++) g[y * n + x] = d[y];
		}
		for (let y = 0; y < n; y++) {
			for (let x = 0; x < n; x++) f[x] = g[y * n + x];
			pass(f);
			for (let x = 0; x < n; x++) g[y * n + x] = d[x];
		}
		return g;
	}

	// Four compass directions (north = -z, east = +x, south = +z, west = -x) with a value each; between them the value
	// is interpolated smoothly (the direction rose of design doc 41.11, reduced to four directions).
	function rose(values, az) {
		let sum = 0, w = 0;
		for (let k = 0; k < 4; k++) {
			const c = Math.cos(az - k * Math.PI / 2);
			if (c > 0) { sum += c * c * values[k]; w += c * c; }
		}
		return w > 0 ? sum / w : values[0];
	}

	function defaults() {
		return {
			seed: 7, n: 224, size: 8192, base: 12,
			ranges: 3, rangeLength: 3200, rangeHeight: 230, rangeWidth: 900, peaks: 3, wiggle: 0.5,
			flank: [1, 1, 1, 1],
			hills: 12, hillHeight: 70, plateaus: 2, cliffShare: 0.35
		};
	}

	function generate(opts) {
		const t0 = (typeof performance !== 'undefined' ? performance : Date).now();
		const P = Object.assign(defaults(), opts || {});
		const n = P.n, size = P.size, cell = size / n, half = size / 2;
		const seed = P.seed | 0;
		const rnd = mulberry32(seed * 7919 + 17);
		const cx = i => (i + 0.5) * cell - half;

		// 1. Flat land mask: noise plus a falloff to the border, small islands removed.
		let land = new Uint8Array(n * n);
		for (let j = 0; j < n; j++) for (let i = 0; i < n; i++) {
			const x = cx(i), z = cx(j);
			const r = Math.hypot(x, z) / (size * 0.48);
			const v = fbm(x / 2600, z / 2600, seed + 3, 4) * 0.8 + (1 - r * r) * 0.45;
			land[j * n + i] = v > 0.5 && i > 1 && j > 1 && i < n - 2 && j < n - 2 ? 1 : 0;
		}
		const smooth = new Uint8Array(n * n);
		for (let j = 1; j < n - 1; j++) for (let i = 1; i < n - 1; i++) {
			let c = 0;
			for (let dj = -1; dj <= 1; dj++) for (let di = -1; di <= 1; di++) c += land[(j + dj) * n + i + di];
			smooth[j * n + i] = c >= 5 ? 1 : 0;
		}
		land = smooth;
		{
			const seen = new Uint8Array(n * n), stack = [];
			for (let s = 0; s < n * n; s++) {
				if (!land[s] || seen[s]) continue;
				const comp = []; stack.push(s); seen[s] = 1;
				while (stack.length) {
					const c = stack.pop(); comp.push(c);
					const i = c % n, j = (c / n) | 0;
					for (const nb of [i > 0 ? c - 1 : -1, i < n - 1 ? c + 1 : -1, j > 0 ? c - n : -1, j < n - 1 ? c + n : -1]) {
						if (nb >= 0 && land[nb] && !seen[nb]) { seen[nb] = 1; stack.push(nb); }
					}
				}
				if (comp.length < 70) for (const c of comp) land[c] = 0;
			}
		}

		// 2. Signed distance to the coast in blocks (positive on land).
		const water = new Uint8Array(n * n);
		for (let i = 0; i < n * n; i++) water[i] = land[i] ? 0 : 1;
		const toWater = edt2(water, n), toLand = edt2(land, n);
		const cd = new Float32Array(n * n);
		for (let i = 0; i < n * n; i++) {
			cd[i] = land[i] ? Math.sqrt(toWater[i]) * cell - cell / 2 : -(Math.sqrt(toLand[i]) * cell - cell / 2);
		}
		const cdAt = (x, z) => {
			const i = Math.min(n - 1, Math.max(0, Math.floor((x + half) / cell)));
			const j = Math.min(n - 1, Math.max(0, Math.floor((z + half) / cell)));
			return cd[j * n + i];
		};
		const randomLandPoint = minCd => {
			for (let t = 0; t < 400; t++) {
				const x = (rnd() - 0.5) * size, z = (rnd() - 0.5) * size;
				if (cdAt(x, z) >= minCd) return [x, z];
			}
			return null;
		};

		function nearestDistance(f, x, z) {
			let best = Infinity;
			for (let i = 0; i + 1 < f.pts.length; i++) {
				const ax = f.pts[i][0], az = f.pts[i][1], ex = f.pts[i + 1][0] - ax, ez = f.pts[i + 1][1] - az;
				const l2 = ex * ex + ez * ez;
				const s = l2 === 0 ? 0 : Math.min(1, Math.max(0, ((x - ax) * ex + (z - az) * ez) / l2));
				best = Math.min(best, Math.hypot(x - ax - s * ex, z - az - s * ez));
			}
			return best;
		}

		// 3. Seeds: mountain ranges (path), hills and plateaus (point).
		const features = [];
		for (let k = 0; k < P.ranges; k++) {
			const p0 = randomLandPoint(600);
			if (!p0) continue;
			const L = P.rangeLength * (0.7 + 0.6 * rnd());
			const step = 200;
			const grow = sign => {
				const pts = []; let ang = rnd() * Math.PI * 2; if (sign < 0) ang += Math.PI;
				let x = p0[0], z = p0[1];
				for (let s = 0; s < L / 2; s += step) {
					ang += (rnd() - 0.5) * P.wiggle * 1.1;
					x += Math.cos(ang) * step; z += Math.sin(ang) * step;
					if (cdAt(x, z) < 250) break;
					pts.push([x, z]);
				}
				return pts;
			};
			const a = grow(1), b = grow(-1);
			const pts = b.reverse().concat([p0], a);
			if (pts.length < 3) continue;
			const peaks = [];
			for (let q = 0; q < P.peaks; q++) peaks.push({ s: 0.12 + 0.76 * rnd(), strength: 0.5 + 0.8 * rnd(), w: 0.05 + 0.05 * rnd() });
			features.push({ kind: 'range', pts, peaks, R: P.rangeWidth * (0.8 + 0.4 * rnd()), H: P.rangeHeight * (0.8 + 0.3 * rnd()), rate: 1.0 });
		}
		// Small features go where no bigger one has its territory (a plot inside a plot would leave a pit in the bigger one)
		const claimed = (x, z, r) => {
			for (const f of features) {
				let d = Infinity;
				for (let i = 0; i < f.pts.length; i++) d = Math.min(d, Math.hypot(x - f.pts[i][0], z - f.pts[i][1]));
				if (f.pts.length > 1) d = Math.min(d, nearestDistance(f, x, z));
				if (d < f.R * 1.25 + r * 0.5) return true;
			}
			return false;
		};
		const freePoint = (minCd, r) => {
			for (let t = 0; t < 60; t++) { const p = randomLandPoint(minCd); if (p && !claimed(p[0], p[1], r)) return p; }
			return null;
		};
		for (let k = 0; k < P.hills; k++) {
			const p = freePoint(300, 450);
			if (p) features.push({ kind: 'hill', pts: [p], R: 250 + 200 * rnd(), H: P.hillHeight * (0.6 + 0.6 * rnd()), rate: 0.7 });
		}
		for (let k = 0; k < P.plateaus; k++) {
			const p = freePoint(500, 800);
			if (p) features.push({ kind: 'plateau', pts: [p], R: 500 + 300 * rnd(), H: 35 + 25 * rnd(), rate: 0.8 });
		}
		for (const f of features) {
			f.len = [0]; // cumulative length along the path
			for (let i = 1; i < f.pts.length; i++) f.len.push(f.len[i - 1] + Math.hypot(f.pts[i][0] - f.pts[i - 1][0], f.pts[i][1] - f.pts[i - 1][1]));
			f.total = f.len[f.len.length - 1] || 1;
			if (f.kind === 'range') {
				// envelope along the axis: high in the middle, lower at the ends, with the peaks on top; normalised to 1
				const env = s => {
					let e = 0.55 + 0.45 * Math.sin(Math.PI * Math.min(1, Math.max(0, s)));
					let bump = 1;
					for (const pk of f.peaks) bump += pk.strength * Math.exp(-Math.pow((s - pk.s) / pk.w, 2));
					return e * bump;
				};
				let max = 0.001;
				for (let q = 0; q <= 100; q++) max = Math.max(max, env(q / 100));
				f.envelope = s => env(s) / max;
			}
		}

		// distance from (x, z) to the shape of a feature: the distance, the path position (0..1) and the direction (azimuth)
		function nearest(f, x, z) {
			let best = Infinity, bs = 0, bx = f.pts[0][0], bz = f.pts[0][1];
			if (f.pts.length === 1) { best = Math.hypot(x - bx, z - bz); }
			else {
				for (let i = 0; i + 1 < f.pts.length; i++) {
					const ax = f.pts[i][0], az = f.pts[i][1], ex = f.pts[i + 1][0] - ax, ez = f.pts[i + 1][1] - az;
					const l2 = ex * ex + ez * ez;
					const t = l2 === 0 ? 0 : Math.min(1, Math.max(0, ((x - ax) * ex + (z - az) * ez) / l2));
					const px = ax + t * ex, pz = az + t * ez, d = Math.hypot(x - px, z - pz);
					if (d < best) { best = d; bx = px; bz = pz; bs = (f.len[i] + t * Math.sqrt(l2)) / f.total; }
				}
			}
			return { d: best, s: bs, az: Math.atan2(x - bx, -(z - bz)) };
		}

		// 4. Competition: every land cell belongs to the feature that reaches it first (distance relative to the reach of the feature,
		// divided by its growth rate). A feature that does not reach a cell leaves it to the default plain.
		const plot = new Int16Array(n * n).fill(-1);
		const landHeight = new Float32Array(n * n);
		const MARGIN = 0.1;
		for (let j = 0; j < n; j++) for (let i = 0; i < n; i++) {
			const c = j * n + i;
			if (!land[c]) continue;
			const x = cx(i), z = cx(j);
			let t1 = Infinity, t2 = Infinity, b1 = -1, bu = 0, bs = 0;
			for (let q = 0; q < features.length; q++) {
				const f = features[q];
				const nr = nearest(f, x, z);
				const reach = f.kind === 'range' ? rose(P.flank, nr.az) : 1;
				const u = nr.d / (f.R * reach);
				if (u >= 1) continue;
				const t = u / f.rate;
				if (t < t1) { t2 = t1; t1 = t; b1 = q; bu = u; bs = nr.s; } else if (t < t2) { t2 = t; }
			}
			plot[c] = b1;
			let h = P.base + 8 * (fbm(x / 1100, z / 1100, seed + 29, 3) - 0.5);
			if (b1 >= 0) {
				const f = features[b1];
				const fade = t2 === Infinity ? 1 : smoothstep(0, MARGIN, t2 - t1);
				let prof;
				if (f.kind === 'range') {
					const ridged = 1 - Math.abs(2 * fbm(x / 450, z / 450, seed + 41, 3) - 1);
					prof = Math.pow(1 - bu * bu, 2) * f.envelope(bs) * (0.55 + 0.45 * ridged);
				} else if (f.kind === 'hill') {
					prof = Math.pow(1 - bu * bu, 2) * (0.85 + 0.3 * fbm(x / 300, z / 300, seed + 53, 2));
				} else {
					prof = 1 - smoothstep(0.55, 0.95, bu);
				}
				h += f.H * prof * fade;
			}
			landHeight[c] = h;
		}

		// 5. The coast: a feature of its own along the whole coast. Beach (long slope) or cliff (short face), chosen from a low
		// frequency noise so that the same kind covers a stretch of coast; the share of cliffs follows from the parameter.
		const cn = new Float32Array(n * n), band = [];
		for (let j = 0; j < n; j++) for (let i = 0; i < n; i++) {
			const c = j * n + i;
			cn[c] = fbm(cx(i) / 1800, cx(j) / 1800, seed + 61, 3);
			if (Math.abs(cd[c]) < 500) band.push(cn[c]);
		}
		band.sort((a, b) => a - b);
		const thr = band.length ? band[Math.min(band.length - 1, Math.floor((1 - P.cliffShare) * band.length))] : 2;
		const height = new Float32Array(n * n), cliff = new Float32Array(n * n);
		for (let c = 0; c < n * n; c++) {
			const wc = P.cliffShare <= 0 ? 0 : P.cliffShare >= 1 ? 1 : smoothstep(thr - 0.03, thr + 0.03, cn[c]);
			cliff[c] = wc;
			const d = cd[c];
			if (d >= 0) {
				const hl = landHeight[c];
				const beach = 1 + (hl - 1) * smoothstep(0, 1, d / 220);
				const face = -6 + (hl + 6) * smoothstep(0, 1, d / 48);
				height[c] = beach + (face - beach) * wc;
			} else {
				const m = -d;
				const tb = Math.min(1, m / 700), tc = Math.min(1, m / 260);
				const beach = 1 - 61 * (1 - (1 - tb) * (1 - tb));
				const face = -6 - 54 * (1 - (1 - tc) * (1 - tc));
				height[c] = beach + (face - beach) * wc;
			}
		}

		const now = (typeof performance !== 'undefined' ? performance : Date).now();
		return { n, size, cell, land, cd, height, plot, cliff, features, params: P, ms: now - t0 };
	}

	const api = { generate, defaults };
	if (typeof module !== 'undefined' && module.exports) module.exports = api; else root.Terrain = api;
})(typeof self !== 'undefined' ? self : this);

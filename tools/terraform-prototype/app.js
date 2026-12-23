// 3D view and controls for terrain.js. Plain script, three.js comes from the page (UMD build).
(function () {
	'use strict';

	const T = window.Terrain;
	const state = Object.assign(T.defaults(), { exaggeration: 2.5, view: 'terrain', spines: true });

	// ---- controls -------------------------------------------------------------------------------------------------------------
	const groups = [
		{ title: 'World', items: [
			{ key: 'seed', label: 'Seed', min: 1, max: 999, step: 1 },
			{ key: 'n', label: 'Grid (cells per side)', min: 128, max: 320, step: 32 },
			{ key: 'cliffShare', label: 'Share of cliffs on the coast', min: 0, max: 1, step: 0.05 }
		] },
		{ title: 'Mountain ranges', items: [
			{ key: 'ranges', label: 'Ranges', min: 0, max: 8, step: 1 },
			{ key: 'rangeLength', label: 'Length (blocks)', min: 1200, max: 6000, step: 100 },
			{ key: 'rangeWidth', label: 'Reach to the side (blocks)', min: 400, max: 1600, step: 50 },
			{ key: 'rangeHeight', label: 'Peak height (blocks)', min: 60, max: 400, step: 10 },
			{ key: 'peaks', label: 'Peaks on the axis', min: 0, max: 8, step: 1 },
			{ key: 'wiggle', label: 'Winding of the axis', min: 0, max: 1.5, step: 0.05 }
		] },
		{ title: 'Flank width per direction (small = steep)', items: [
			{ key: 'flank0', label: 'North', min: 0.3, max: 2, step: 0.05, flank: 0 },
			{ key: 'flank1', label: 'East', min: 0.3, max: 2, step: 0.05, flank: 1 },
			{ key: 'flank2', label: 'South', min: 0.3, max: 2, step: 0.05, flank: 2 },
			{ key: 'flank3', label: 'West', min: 0.3, max: 2, step: 0.05, flank: 3 }
		] },
		{ title: 'Hills and plateaus', items: [
			{ key: 'hills', label: 'Hills', min: 0, max: 40, step: 1 },
			{ key: 'hillHeight', label: 'Hill height (blocks)', min: 20, max: 160, step: 5 },
			{ key: 'plateaus', label: 'Plateaus', min: 0, max: 8, step: 1 }
		] },
		{ title: 'Display', items: [
			{ key: 'exaggeration', label: 'Vertical exaggeration', min: 1, max: 6, step: 0.25, display: true }
		] }
	];

	const panelBody = document.getElementById('controls');
	const outputs = {};
	function valueOf(item) { return item.flank !== undefined ? state.flank[item.flank] : state[item.key]; }
	function setValue(item, v) { if (item.flank !== undefined) state.flank[item.flank] = v; else state[item.key] = v; }
	for (const g of groups) {
		const fs = document.createElement('fieldset');
		const lg = document.createElement('legend'); lg.textContent = g.title; fs.appendChild(lg);
		for (const item of g.items) {
			const row = document.createElement('label'); row.className = 'row';
			const name = document.createElement('span'); name.textContent = item.label;
			const out = document.createElement('output');
			const input = document.createElement('input');
			input.type = 'range'; input.id = 'c-' + item.key; input.min = item.min; input.max = item.max; input.step = item.step; input.value = valueOf(item);
			out.textContent = valueOf(item);
			outputs[item.key] = { input, out };
			input.addEventListener('input', () => {
				const v = Number(input.value); setValue(item, v); out.textContent = v;
				if (item.display) applyHeights(); else schedule();
			});
			row.append(name, out, input); fs.appendChild(row);
		}
		panelBody.appendChild(fs);
	}
	function syncControls() { for (const g of groups) for (const item of g.items) { const o = outputs[item.key]; o.input.value = valueOf(item); o.out.textContent = valueOf(item); } }

	document.getElementById('reroll').addEventListener('click', () => { state.seed = 1 + Math.floor(Math.random() * 999); syncControls(); generate(); });
	for (const b of document.querySelectorAll('[data-view]')) b.addEventListener('click', () => { state.view = b.dataset.view; markButtons(); recolor(); });
	document.getElementById('spines').addEventListener('change', e => { state.spines = e.target.checked; spineGroup.visible = state.spines; });
	function markButtons() { for (const b of document.querySelectorAll('[data-view]')) b.setAttribute('aria-pressed', String(b.dataset.view === state.view)); }
	markButtons();

	// ---- scene ----------------------------------------------------------------------------------------------------------------
	const canvas = document.getElementById('scene');
	const renderer = new THREE.WebGLRenderer({ canvas, antialias: true });
	renderer.setPixelRatio(Math.min(2, window.devicePixelRatio || 1));
	const scene = new THREE.Scene();
	scene.background = new THREE.Color(0x0c1218);
	scene.fog = new THREE.Fog(0x0c1218, 14000, 34000);
	const camera = new THREE.PerspectiveCamera(45, 1, 50, 60000);
	scene.add(new THREE.HemisphereLight(0xdfe9f3, 0x2a3320, 0.85));
	const sun = new THREE.DirectionalLight(0xfff1d6, 0.9); sun.position.set(-5000, 7000, -3000); scene.add(sun);

	let terrain = null, mesh = null, water = null;
	const spineGroup = new THREE.Group(); scene.add(spineGroup);

	// ---- simple orbit controls (mouse and touch) -------------------------------------------------------------------------------
	const view = { target: new THREE.Vector3(0, 0, 0), dist: 12000, yaw: 0.6, pitch: 0.75 };
	function placeCamera() {
		const cp = Math.cos(view.pitch);
		camera.position.set(view.target.x + view.dist * cp * Math.sin(view.yaw), view.target.y + view.dist * Math.sin(view.pitch), view.target.z + view.dist * cp * Math.cos(view.yaw));
		camera.lookAt(view.target);
	}
	function pan(dx, dz) {
		const s = view.dist * 0.0012;
		view.target.x += (-dx * Math.cos(view.yaw) + dz * Math.sin(view.yaw)) * s;
		view.target.z += (dx * Math.sin(view.yaw) + dz * Math.cos(view.yaw)) * s;
	}
	const pointers = new Map();
	let lastPinch = 0;
	canvas.addEventListener('pointerdown', e => { canvas.setPointerCapture(e.pointerId); pointers.set(e.pointerId, { x: e.clientX, y: e.clientY, button: e.button }); lastPinch = 0; });
	canvas.addEventListener('pointerup', e => pointers.delete(e.pointerId));
	canvas.addEventListener('pointercancel', e => pointers.delete(e.pointerId));
	canvas.addEventListener('pointermove', e => {
		const p = pointers.get(e.pointerId); if (!p) return;
		const dx = e.clientX - p.x, dy = e.clientY - p.y; p.x = e.clientX; p.y = e.clientY;
		if (pointers.size === 1) {
			if (p.button === 2 || p.button === 1 || e.shiftKey) pan(dx, dy);
			else { view.yaw -= dx * 0.006; view.pitch = Math.min(1.5, Math.max(0.08, view.pitch + dy * 0.006)); }
		} else if (pointers.size === 2) {
			const [a, b] = [...pointers.values()];
			const d = Math.hypot(a.x - b.x, a.y - b.y);
			if (lastPinch) view.dist = Math.min(40000, Math.max(800, view.dist * lastPinch / d));
			lastPinch = d; pan(dx / 2, dy / 2);
		}
		placeCamera();
	});
	canvas.addEventListener('wheel', e => { e.preventDefault(); view.dist = Math.min(40000, Math.max(800, view.dist * Math.exp(e.deltaY * 0.001))); placeCamera(); }, { passive: false });
	canvas.addEventListener('contextmenu', e => e.preventDefault());
	document.getElementById('cam-iso').addEventListener('click', () => { Object.assign(view, { dist: 12000, yaw: 0.6, pitch: 0.75 }); view.target.set(0, 0, 0); placeCamera(); });
	document.getElementById('cam-top').addEventListener('click', () => { Object.assign(view, { dist: 14000, yaw: 0, pitch: 1.5 }); view.target.set(0, 0, 0); placeCamera(); });

	function resize() {
		const w = canvas.clientWidth, h = canvas.clientHeight;
		renderer.setSize(w, h, false); camera.aspect = w / h; camera.updateProjectionMatrix();
	}
	window.addEventListener('resize', resize);

	// ---- terrain mesh -------------------------------------------------------------------------------------------------------
	const C = hex => new THREE.Color(hex);
	const palette = { deep: C(0x0d2b47), shallow: C(0x2a7d8c), sand: C(0xd9c68c), grass: C(0x6f9f4c), forest: C(0x47713a), rock: C(0x8b8a84), snow: C(0xf1f4f6) };
	function mix(a, b, t, out) { return out.copy(a).lerp(b, Math.min(1, Math.max(0, t))); }
	function terrainColor(h, slope, out) {
		if (h < 0) return mix(palette.shallow, palette.deep, -h / 55, out);
		if (h < 5) return mix(palette.shallow, palette.sand, h / 2.5, out);
		if (h < 9) mix(palette.sand, palette.grass, (h - 5) / 4, out); else mix(palette.grass, palette.forest, (h - 12) / 70, out);
		mix(out, palette.rock, Math.max((h - 80) / 90, (slope - 0.18) * 4), out);
		return mix(out, palette.snow, (h - 175) / 40, out);
	}
	function hashColor(i, out) {
		const hue = ((i * 0.61803398875) % 1);
		return out.setHSL(hue, 0.55, 0.52);
	}

	function build() {
		const r = terrain, n = r.n;
		if (mesh) { scene.remove(mesh); mesh.geometry.dispose(); }
		const geo = new THREE.BufferGeometry();
		const pos = new Float32Array(n * n * 3);
		for (let j = 0; j < n; j++) for (let i = 0; i < n; i++) { const k = (j * n + i) * 3; pos[k] = (i + 0.5) * r.cell - r.size / 2; pos[k + 2] = (j + 0.5) * r.cell - r.size / 2; }
		const idx = new Uint32Array((n - 1) * (n - 1) * 6); let q = 0;
		for (let j = 0; j < n - 1; j++) for (let i = 0; i < n - 1; i++) {
			const a = j * n + i, b = a + 1, c = a + n, d = c + 1;
			idx[q++] = a; idx[q++] = c; idx[q++] = b; idx[q++] = b; idx[q++] = c; idx[q++] = d;
		}
		geo.setAttribute('position', new THREE.BufferAttribute(pos, 3));
		geo.setAttribute('color', new THREE.BufferAttribute(new Float32Array(n * n * 3), 3));
		geo.setIndex(new THREE.BufferAttribute(idx, 1));
		mesh = new THREE.Mesh(geo, new THREE.MeshStandardMaterial({ vertexColors: true, roughness: 0.95, metalness: 0 }));
		scene.add(mesh);
		if (!water) {
			water = new THREE.Mesh(new THREE.PlaneGeometry(r.size, r.size), new THREE.MeshStandardMaterial({ color: 0x2f86b8, transparent: true, opacity: 0.5, roughness: 0.7, depthWrite: false }));
			water.rotation.x = -Math.PI / 2; scene.add(water);
		}
		applyHeights();
	}

	function applyHeights() {
		if (!mesh) return;
		const r = terrain, pos = mesh.geometry.attributes.position, e = state.exaggeration;
		for (let i = 0; i < r.n * r.n; i++) pos.setY(i, r.height[i] * e);
		pos.needsUpdate = true; mesh.geometry.computeVertexNormals(); water.position.y = 0.4 * e;
		recolor(); drawSpines();
	}

	function recolor() {
		if (!mesh) return;
		const r = terrain, col = mesh.geometry.attributes.color, nrm = mesh.geometry.attributes.normal, out = new THREE.Color();
		for (let i = 0; i < r.n * r.n; i++) {
			const slope = 1 - nrm.getY(i);
			if (state.view === 'plots') {
				if (r.land[i] || r.cd[i] > -450) {
					const p = r.plot[i];
					if (r.cd[i] < 250 && r.cd[i] > -450) out.set(r.cliff[i] > 0.5 ? 0xd2493c : 0xe8c75a);
					else if (!r.land[i]) out.set(0x16222e);
					else if (p < 0) out.set(0x5d6b55); else hashColor(p + 1, out);
				} else out.set(0x0e1822);
			} else if (state.view === 'height') {
				const t = Math.min(1, Math.max(0, (r.height[i] + 60) / 300));
				out.setHSL(0.66 - 0.66 * t, 0.7, 0.2 + 0.4 * t);
			} else terrainColor(r.height[i], slope, out);
			col.setXYZ(i, out.r, out.g, out.b);
		}
		col.needsUpdate = true;
	}

	function drawSpines() {
		while (spineGroup.children.length) { const o = spineGroup.children.pop(); o.geometry.dispose(); o.material.dispose(); }
		const e = state.exaggeration, r = terrain;
		for (const f of r.features) {
			if (f.kind !== 'range') continue;
			const pts = f.pts.map(p => new THREE.Vector3(p[0], 30 * e + sampleHeight(p[0], p[1]) * e, p[1]));
			spineGroup.add(new THREE.Line(new THREE.BufferGeometry().setFromPoints(pts), new THREE.LineBasicMaterial({ color: 0xff9a3c })));
		}
		spineGroup.visible = state.spines;
	}
	function sampleHeight(x, z) {
		const r = terrain, i = Math.min(r.n - 1, Math.max(0, Math.floor((x + r.size / 2) / r.cell))), j = Math.min(r.n - 1, Math.max(0, Math.floor((z + r.size / 2) / r.cell)));
		return r.height[j * r.n + i];
	}

	// ---- generation -----------------------------------------------------------------------------------------------------------
	let timer = 0;
	function schedule() { clearTimeout(timer); timer = setTimeout(generate, 90); }
	function generate() {
		terrain = T.generate(state);
		build();
		let land = 0; for (const l of terrain.land) land += l;
		const counts = { range: 0, hill: 0, plateau: 0 }; for (const f of terrain.features) counts[f.kind]++;
		document.getElementById('stats').textContent = terrain.n + ' x ' + terrain.n + ' cells of ' + Math.round(terrain.cell) + ' blocks, ' + Math.round(terrain.ms) + ' ms, land '
			+ Math.round(100 * land / terrain.land.length) + ' %, ' + counts.range + ' ranges, ' + counts.hill + ' hills, ' + counts.plateau + ' plateaus';
	}

	function frame() { renderer.render(scene, camera); requestAnimationFrame(frame); }
	if (window.innerWidth < 560) document.querySelector('details.panel').removeAttribute('open');
	resize(); placeCamera(); generate(); frame();
	window.__terraform = { state, regenerate: generate };
})();

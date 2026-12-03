// Ariadne decision-tree 3D previewer — right pane of asset-editor.html.
//
// Renders the selected map as spheres (nodes) joined by lines (links), with
// each node's assets orbiting it like satellites. Reacts to the editor via
// the window "ariadne:changed" CustomEvent and to the map dropdown directly.
//
// All data comes from the authoring API under the same context path as the
// page (never a hardcoded host): BASE is derived from location.pathname.

import * as THREE from 'three';
import { OrbitControls } from 'three/addons/OrbitControls.js';

const BASE = location.pathname.replace(/\/asset-editor\.html$/, '');
const api = (path) => BASE + '/api/authoring' + path;

// ---------------------------------------------------------------- palette --

const NODE_COLORS = { START: 0xd4af37, MIDDLE: 0x4c6ef5, END: 0xff6b6b };
const NODE_FALLBACK = 0xadb5bd;
const LINK_COLOR = 0x9aa4b2;
const HIDDEN_LINK_COLOR = 0x5c636e;
// Asset colors are built from the corpus type list (/api/authoring/asset-types),
// so a folder added to the library shows up in the legend without a code change.
// Scene and Bundle keep pinned colors; every other type gets a deterministic hue
// from its own name, so VPDImage is the same color on every machine and reload.
const ASSET_FALLBACK = 0xffffff;
const PINNED_COLORS = { Scene: 0x74c0fc, Bundle: 0xd0a06b };
const assetColors = {};
const hex = (c) => '#' + c.toString(16).padStart(6, '0');

// Unpublished (draft) maps render their value labels in amber and carry an
// explicit "(preview)" tag, so a glance distinguishes live from draft-only.
const PREVIEW_TAG = ' (preview)';
const PREVIEW_COLOR = '#f0b429';

// ------------------------------------------------------------------- setup --

const pane = document.getElementById('threePane');
const canvas = document.getElementById('threeCanvas');
const tooltipEl = document.getElementById('threeTooltip');
const legendEl = document.getElementById('threeLegend');
const statusEl = document.getElementById('threeStatus');
const placeholderEl = document.getElementById('threePlaceholder');

let renderer;
try {
    renderer = new THREE.WebGLRenderer({ canvas, antialias: true });
} catch (err) {
    placeholderEl.textContent = 'WebGL unavailable: ' + err.message;
    placeholderEl.classList.remove('hidden');
    throw err;
}
renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));

const scene = new THREE.Scene();
scene.background = new THREE.Color(0x0a0c10);
scene.fog = new THREE.Fog(0x0a0c10, 90, 220);

const camera = new THREE.PerspectiveCamera(55, 1, 0.1, 500);
camera.position.set(0, 14, 34);

const controls = new OrbitControls(camera, canvas);
controls.enableDamping = true;
controls.dampingFactor = 0.08;
controls.maxDistance = 180;

scene.add(new THREE.AmbientLight(0xffffff, 0.55));
const key = new THREE.DirectionalLight(0xffffff, 1.8);
key.position.set(8, 16, 10);
scene.add(key);
const rim = new THREE.DirectionalLight(0x8899ff, 0.5);
rim.position.set(-10, -6, -8);
scene.add(rim);

const grid = new THREE.GridHelper(120, 60, 0x1d232d, 0x13171e);
grid.position.y = -4;
scene.add(grid);

// One root group per map build; rebuilds dispose and replace it.
let graphGroup = new THREE.Group();
scene.add(graphGroup);

const timer = new THREE.Timer();
timer.connect(document);

function resize() {
    const w = pane.clientWidth, h = pane.clientHeight;
    if (!w || !h) return;
    renderer.setSize(w, h, false);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
}
new ResizeObserver(resize).observe(pane);
resize();

// ------------------------------------------------------------------ fetch --

async function fetchJson(url) {
    const res = await fetch(url);
    if (!res.ok) throw new Error(url + ' -> HTTP ' + res.status);
    return res.json();
}

// A color from the type name alone: hash the name to a hue, then let THREE build
// the RGB. Deterministic, so a reload never reshuffles the legend, and it needs
// no palette to keep in step with the corpus.
function hueColor(name) {
    let h = 0;
    for (let i = 0; i < name.length; i++) {
        h = (h * 31 + name.charCodeAt(i)) % 360;
    }
    return new THREE.Color().setHSL(h / 360, 0.62, 0.62).getHex();
}

function assetColor(type) {
    if (PINNED_COLORS[type] !== undefined) return PINNED_COLORS[type];
    return assetColors[type] !== undefined ? assetColors[type] : ASSET_FALLBACK;
}

async function loadAssetTypes() {
    const types = await fetchJson(api('/asset-types'));
    for (const t of types) {
        assetColors[t.name] = assetColor(t.name) !== ASSET_FALLBACK
            ? assetColor(t.name)
            : hueColor(t.name);
    }
    buildLegend();
}

let mapsCache = null;
async function getMaps() {
    if (!mapsCache) mapsCache = await fetchJson(api('/maps'));
    return mapsCache;
}

// No whole-graph endpoint exists: fetch nodes, then links + assets per node.
async function fetchGraph(slug) {
    const nodes = await fetchJson(api('/maps/' + slug + '/nodes'));
    return Promise.all(nodes.map(async (node) => {
        const [links, assets] = await Promise.all([
            fetchJson(api('/maps/' + slug + '/nodes/' + node.id + '/links')),
            fetchJson(api('/maps/' + slug + '/nodes/' + node.id + '/assets'))
        ]);
        return { node, links, assets };
    }));
}

// ----------------------------------------------------------------- layout --

const TARGET_SPREAD = 36; // world units across the longest authored axis

function computePositions(graph, startNodeId) {
    const nodes = graph.map((g) => g.node);
    const pos = new Map();
    if (!nodes.length) return pos;

    const xs = nodes.map((n) => n.x || 0);
    const ys = nodes.map((n) => n.y || 0);
    const spreadX = Math.max(...xs) - Math.min(...xs);
    const spreadY = Math.max(...ys) - Math.min(...ys);

    if (spreadX >= 1 || spreadY >= 1) {
        // Authoring coordinates are non-trivial: use them, scaled into 3D.
        // Authored +y grows downward on the 2D canvas; keep that reading
        // order by mapping it onto +z (away from the default camera).
        const scale = TARGET_SPREAD / Math.max(spreadX, spreadY);
        const cx = (Math.max(...xs) + Math.min(...xs)) / 2;
        const cy = (Math.max(...ys) + Math.min(...ys)) / 2;
        for (const n of nodes) {
            pos.set(String(n.id),
                new THREE.Vector3(((n.x || 0) - cx) * scale, 0, ((n.y || 0) - cy) * scale));
        }
        return pos;
    }

    // Degenerate (all zero): automatic layered tree layout, START at the root.
    const kids = new Map(nodes.map((n) => [String(n.id), []]));
    for (const g of graph) {
        for (const l of g.links) {
            if (l.targetRef != null && kids.has(String(l.targetRef))) {
                kids.get(String(g.node.id)).push(String(l.targetRef));
            }
        }
    }
    const root = nodes.find((n) => String(n.id) === String(startNodeId))
        || nodes.find((n) => n.type === 'START')
        || nodes[0];
    const depth = new Map([[String(root.id), 0]]);
    const queue = [String(root.id)];
    while (queue.length) {
        const id = queue.shift();
        for (const c of kids.get(id) || []) {
            if (!depth.has(c)) { depth.set(c, depth.get(id) + 1); queue.push(c); }
        }
    }
    for (const n of nodes) {
        if (!depth.has(String(n.id))) depth.set(String(n.id), 0); // unreachable
    }
    const layers = new Map();
    for (const n of nodes) {
        const d = depth.get(String(n.id));
        if (!layers.has(d)) layers.set(d, []);
        layers.get(d).push(n);
    }
    const maxDepth = Math.max(...layers.keys());
    for (const [d, list] of layers) {
        list.forEach((n, i) => {
            pos.set(String(n.id), new THREE.Vector3(
                (d - maxDepth / 2) * 8,
                0,
                (i - (list.length - 1) / 2) * 6
            ));
        });
    }
    return pos;
}

// ----------------------------------------------------------------- labels --

function makeLabel(text, { fontSize = 44, color = '#eef2f7', bg = 'rgba(10,13,18,0.78)', scale = 0.011 } = {}) {
    const pad = Math.round(fontSize * 0.34);
    const font = `600 ${fontSize}px system-ui, -apple-system, "Segoe UI", sans-serif`;
    const probe = document.createElement('canvas').getContext('2d');
    probe.font = font;
    const w = Math.ceil(probe.measureText(text).width) + pad * 2;
    const h = fontSize + pad * 2;

    const cv = document.createElement('canvas');
    cv.width = w; cv.height = h;
    const ctx = cv.getContext('2d');
    ctx.font = font;
    ctx.fillStyle = bg;
    const r = h * 0.28;
    ctx.beginPath();
    ctx.roundRect(0, 0, w, h, r);
    ctx.fill();
    ctx.fillStyle = color;
    ctx.textBaseline = 'middle';
    ctx.fillText(text, pad, h / 2 + 1);

    const tex = new THREE.CanvasTexture(cv);
    tex.colorSpace = THREE.SRGBColorSpace;
    tex.anisotropy = renderer.capabilities.getMaxAnisotropy();
    const sprite = new THREE.Sprite(new THREE.SpriteMaterial({
        map: tex, transparent: true, depthWrite: false
    }));
    sprite.scale.set(w * scale, h * scale, 1);
    sprite.renderOrder = 5;
    return sprite;
}

const truncate = (s, n) => (s && s.length > n) ? s.slice(0, n - 1) + '…' : (s || '');

// What a sphere reads. The author's name when there is one, else the file the
// value points at, else the type: a Bundle or an unnamed Scene stores no name,
// and a sphere labelled with the bare type tells the reader nothing.
function assetLabel(asset) {
    if (asset && asset.name) return asset.name;
    const leaf = String((asset && asset.value) || '').split(/[\\/]/).pop();
    const stem = leaf.replace(/\.[^.]+$/, '');
    return stem || (asset && asset.type) || '';
}

function stripHtml(html) {
    if (!html) return '';
    const tmp = document.createElement('div');
    tmp.innerHTML = html;
    return (tmp.textContent || '').replace(/\s+/g, ' ').trim();
}

// ------------------------------------------------------------------ build --

const sharedSphere = new THREE.SphereGeometry(1, 32, 20);
const sharedCone = new THREE.ConeGeometry(0.28, 0.8, 14);

let pickables = [];   // meshes/lines the raycaster tests
let orbits = [];      // animated asset satellites

function disposeGroup(group) {
    group.traverse((obj) => {
        if (obj.geometry) obj.geometry.dispose();
        const mats = Array.isArray(obj.material) ? obj.material : (obj.material ? [obj.material] : []);
        for (const m of mats) {
            if (m.map) m.map.dispose();
            m.dispose();
        }
    });
    group.clear();
}

function nodeLabel(n) {
    return truncate(n.title || stripHtml(n.text) || ('Node ' + n.id), 30);
}

function buildGraph(graph, positions, preview = false) {
    disposeGroup(graphGroup);
    scene.remove(graphGroup);
    graphGroup = new THREE.Group();
    scene.add(graphGroup);
    pickables = [];
    orbits = [];

    const posOf = (id) => positions.get(String(id));
    let linkCount = 0, assetCount = 0;

    // --- nodes ---
    for (const g of graph) {
        const n = g.node;
        const p = posOf(n.id) || new THREE.Vector3();
        const color = NODE_COLORS[n.type] ?? NODE_FALLBACK;
        const radius = n.type === 'START' ? 1.35 : 1.1;

        const mat = new THREE.MeshStandardMaterial({
            color, emissive: color, emissiveIntensity: 0.28,
            roughness: 0.38, metalness: 0.12
        });
        const mesh = new THREE.Mesh(sharedSphere, mat);
        mesh.scale.setScalar(radius);
        mesh.position.copy(p);
        mesh.userData = { kind: 'node', node: n, baseEmissive: 0.28 };
        graphGroup.add(mesh);
        pickables.push(mesh);

        const label = makeLabel(nodeLabel(n) + (preview ? PREVIEW_TAG : ''), {
            fontSize: n.type === 'START' ? 48 : 42,
            color: preview ? PREVIEW_COLOR : (n.type === 'START' ? '#f5e3b3' : '#eef2f7')
        });
        label.position.copy(p).add(new THREE.Vector3(0, radius + 1.0, 0));
        graphGroup.add(label);

        // --- assets orbiting this node ---
        const assets = g.assets || [];
        assets.forEach((asset, i) => {
            assetCount++;
            const acolor = assetColor(asset.type);
            // Distinct radius AND distinct orbital plane per asset index, so
            // orbits on the same node never cross visually.
            const radiusO = 2.1 + i * 0.6;
            const inclination = (i / Math.max(assets.length, 1)) * Math.PI;
            const tilt = i * 2.39996; // golden angle
            const euler = new THREE.Euler(inclination, tilt, 0);

            const amesh = new THREE.Mesh(sharedSphere, new THREE.MeshStandardMaterial({
                color: acolor, emissive: acolor, emissiveIntensity: 0.45,
                roughness: 0.3, metalness: 0.2
            }));
            amesh.scale.setScalar(0.3);
            amesh.userData = { kind: 'asset', asset, node: n, baseEmissive: 0.45 };
            graphGroup.add(amesh);
            pickables.push(amesh);

            // faint orbit ring so the planetary path reads at a glance
            const pts = [];
            for (let k = 0; k <= 96; k++) {
                const a = (k / 96) * Math.PI * 2;
                pts.push(new THREE.Vector3(Math.cos(a) * radiusO, 0, Math.sin(a) * radiusO));
            }
            const ring = new THREE.Line(
                new THREE.BufferGeometry().setFromPoints(pts),
                new THREE.LineBasicMaterial({ color: acolor, transparent: true, opacity: 0.25 })
            );
            ring.rotation.copy(euler);
            ring.position.copy(p);
            graphGroup.add(ring);

            const alabel = makeLabel(truncate(assetLabel(asset), 22), {
                fontSize: 32, color: hex(acolor), bg: 'rgba(10,13,18,0.7)', scale: 0.008
            });
            graphGroup.add(alabel);

            orbits.push({
                center: p.clone(), radius: radiusO, euler,
                phase: i * 1.7, speed: 0.55 + i * 0.12,
                mesh: amesh, label: alabel
            });
        });
    }

    // --- links ---
    for (const g of graph) {
        const from = g.node;
        const a = posOf(from.id);
        if (!a) continue;
        for (const l of g.links || []) {
            if (l.targetRef == null || !posOf(l.targetRef)) continue;
            const b = posOf(l.targetRef);
            const color = l.hidden ? HIDDEN_LINK_COLOR : LINK_COLOR;
            const opacity = l.hidden ? 0.22 : 0.85;

            const line = new THREE.Line(
                new THREE.BufferGeometry().setFromPoints([a, b]),
                new THREE.LineBasicMaterial({ color, transparent: true, opacity })
            );
            const ud = { kind: 'link', link: l, from, baseEmissive: 0 };
            line.userData = ud;
            graphGroup.add(line);
            pickables.push(line);

            // direction arrow
            const dir = b.clone().sub(a);
            const len = dir.length();
            dir.normalize();
            const cone = new THREE.Mesh(sharedCone, new THREE.MeshStandardMaterial({
                color, emissive: color, emissiveIntensity: 0.3,
                transparent: true, opacity: Math.max(opacity, 0.5)
            }));
            cone.position.copy(a).addScaledVector(dir, len * 0.72);
            cone.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), dir);
            cone.userData = ud;
            graphGroup.add(cone);
            pickables.push(cone);

            const mid = a.clone().lerp(b, 0.5);
            const label = makeLabel((l.number ?? '?') + '. ' + truncate(l.label || '(no label)', 26) + (preview ? PREVIEW_TAG : ''), {
                fontSize: 34,
                color: preview ? PREVIEW_COLOR : (l.hidden ? '#8b93a1' : '#d5dbe4'),
                bg: 'rgba(10,13,18,0.7)',
                scale: 0.009
            });
            label.position.copy(mid).add(new THREE.Vector3(0, 0.85, 0));
            graphGroup.add(label);
            linkCount++;
        }
    }
    return { linkCount, assetCount };
}

// ------------------------------------------------------------ camera fit --

function fitCamera(positions) {
    if (!positions.size) return;
    const box = new THREE.Box3();
    for (const p of positions.values()) box.expandByPoint(p);
    const sphere = box.getBoundingSphere(new THREE.Sphere());
    const center = sphere.center.clone();
    // Narrow panes shrink the horizontal FOV; fit against both axes so a wide
    // chain never clips on a tall canvas.
    const fovV = (camera.fov * Math.PI) / 180;
    const fovH = 2 * Math.atan(Math.tan(fovV / 2) * camera.aspect);
    const dist = Math.max(
        sphere.radius / Math.sin(fovV / 2),
        sphere.radius / Math.sin(fovH / 2),
        14
    ) * 1.15;
    const dir = new THREE.Vector3(0.35, 0.55, 0.8).normalize();
    camera.position.copy(center).addScaledVector(dir, dist);
    controls.target.copy(center);
    controls.update();
    // The legend panel overlays the right side of the canvas; slide the graph
    // into the clear area so nothing hides behind it on first paint.
    const legendW = legendEl.offsetWidth || 0;
    const canvasW = canvas.clientWidth || 1;
    const frac = Math.min(0.4, (legendW / canvasW) * 0.5);
    if (frac > 0.02) {
        const viewW = 2 * dist * Math.tan(fovH / 2);
        const right = new THREE.Vector3().setFromMatrixColumn(camera.matrixWorld, 0);
        const shift = right.multiplyScalar(viewW * frac);
        camera.position.add(shift);
        controls.target.add(shift);
        controls.update();
    }
}

// ---------------------------------------------------------------- legend --

function legendRow(colorCss, text, swatch = 'dot') {
    return `<div class="lg-row"><span class="lg-sw lg-${swatch}" style="background:${colorCss}"></span>${text}</div>`;
}

function buildLegend() {
    let html = '<h3>Legend</h3>';
    for (const [type, color] of Object.entries(NODE_COLORS)) {
        html += legendRow(hex(color), type + ' node');
    }
    html += legendRow(hex(LINK_COLOR), 'Link (option)');
    html += legendRow(hex(HIDDEN_LINK_COLOR), 'Hidden link (dimmed)', 'dot faded');
    html += legendRow(PREVIEW_COLOR, 'Unpublished value (preview)');
    html += '<div class="lg-sep"></div>';
    for (const [type, color] of Object.entries(assetColors)) {
        html += legendRow(hex(color), type + ' asset');
    }
    legendEl.innerHTML = html;
}
buildLegend();
// Scene, then Bundle directly under it, then the rest as the corpus lists them.
loadAssetTypes().catch(() => {});

// ----------------------------------------------------------------- hover --

const raycaster = new THREE.Raycaster();
raycaster.params.Line.threshold = 0.55;
const pointer = new THREE.Vector2();
let hovered = null;

function tooltipHtml(ud) {
    if (ud.kind === 'node') {
        const n = ud.node;
        const body = stripHtml(n.text);
        return `<div class="tt-title">${nodeLabel(n)}${previewMode ? PREVIEW_TAG : ''}</div>
            <div class="tt-meta">${n.type} · node ${n.id}${n.visitOnce ? ' · visit once' : ''}${previewMode ? ' · preview' : ''}</div>
            <div class="tt-body">${body ? truncate(body, 400) : '<em>(no text)</em>'}</div>`;
    }
    if (ud.kind === 'link') {
        const l = ud.link;
        const cond = l.condition ? JSON.stringify(l.condition) : null;
        return `<div class="tt-title">${(l.number ?? '?')}. ${l.label || '(no label)'}</div>
            <div class="tt-meta">link ${ud.from.id} → ${l.targetRef}${l.hidden ? ' · hidden' : ''}${previewMode ? ' · preview' : ''}</div>
            ${cond ? `<div class="tt-body">condition: ${truncate(cond, 200)}</div>` : ''}`;
    }
    if (ud.kind === 'asset') {
        const a = ud.asset;
        return `<div class="tt-title">${a.name || '(unnamed)'}</div>
            <div class="tt-meta">${a.type} · on node ${a.nodeId}${a.displace ? ' · displace' : ''}</div>
            <div class="tt-body">${a.value ? 'value: ' + truncate(String(a.value), 200) : ''}${a.target ? '<br>target: ' + truncate(String(a.target), 120) : ''}</div>`;
    }
    return '';
}

function setHover(obj, clientX, clientY) {
    if (hovered && hovered !== obj) {
        hovered.material.emissiveIntensity = hovered.userData.baseEmissive;
    }
    hovered = obj || null;
    if (!hovered) {
        tooltipEl.classList.add('hidden');
        canvas.style.cursor = 'grab';
        return;
    }
    hovered.material.emissiveIntensity = 0.95;
    canvas.style.cursor = 'pointer';
    tooltipEl.innerHTML = tooltipHtml(hovered.userData);
    tooltipEl.classList.remove('hidden');
    const r = pane.getBoundingClientRect();
    let x = clientX - r.left + 14;
    let y = clientY - r.top + 14;
    const tw = tooltipEl.offsetWidth, th = tooltipEl.offsetHeight;
    if (x + tw > r.width - 8) x = clientX - r.left - tw - 14;
    if (y + th > r.height - 8) y = clientY - r.top - th - 14;
    tooltipEl.style.left = x + 'px';
    tooltipEl.style.top = y + 'px';
}

canvas.addEventListener('pointermove', (ev) => {
    const rect = canvas.getBoundingClientRect();
    pointer.set(
        ((ev.clientX - rect.left) / rect.width) * 2 - 1,
        -((ev.clientY - rect.top) / rect.height) * 2 + 1
    );
    raycaster.setFromCamera(pointer, camera);
    const hits = raycaster.intersectObjects(pickables, false);
    setHover(hits.length ? hits[0].object : null, ev.clientX, ev.clientY);
});
canvas.addEventListener('pointerleave', () => setHover(null));

// ------------------------------------------------------------------ load --

let currentSlug = null;
let loadSeq = 0;
let previewMode = false;

async function load(slug, { refit = true } = {}) {
    const seq = ++loadSeq;
    if (!slug) {
        currentSlug = null;
        disposeGroup(graphGroup);
        pickables = []; orbits = [];
        placeholderEl.textContent = 'Select a map to preview its decision tree.';
        placeholderEl.classList.remove('hidden');
        statusEl.textContent = '';
        return;
    }
    statusEl.textContent = 'Loading ' + slug + '…';
    try {
        const [maps, graph] = await Promise.all([getMaps(), fetchGraph(slug)]);
        if (seq !== loadSeq) return; // a newer load superseded this one
        const map = maps.find((m) => m.slug === slug) || {};
        const preview = map.status === 'DRAFT';
        previewMode = preview;
        const positions = computePositions(graph, map.startNodeId);
        const counts = buildGraph(graph, positions, preview);
        if (refit || currentSlug !== slug) fitCamera(positions);
        currentSlug = slug;
        placeholderEl.classList.add('hidden');
        statusEl.textContent =
            `${map.name || slug}${preview ? ' · preview (unpublished)' : ''} · ${graph.length} nodes · ${counts.linkCount} links · ${counts.assetCount} assets`;
    } catch (err) {
        if (seq !== loadSeq) return;
        console.error('tree3d load failed', err);
        statusEl.textContent = 'Load failed: ' + err.message;
        placeholderEl.textContent = 'Could not load map "' + slug + '".';
        placeholderEl.classList.remove('hidden');
    }
}

// ------------------------------------------------------------- event bus --

// The editor dispatches "ariadne:changed" after every successful save; the
// map dropdown is watched directly (the editor dispatches there too, but a
// direct listener keeps this pane working even if that changes).
window.addEventListener('ariadne:changed', (ev) => {
    const slug = (ev.detail && ev.detail.slug) || currentSlug;
    if (!slug) return;
    load(slug, { refit: false }); // keep the user's camera on live refresh
});

const mapSelectEl = document.getElementById('mapSelect');
mapSelectEl.addEventListener('change', (ev) => {
    mapsCache = null; // a publish may have created a new draft revision
    load(ev.target.value, { refit: true });
});
// This module is deferred, so the editor's initial loadMaps() auto-select may
// have fired its change event before the listener above existed. Pick up an
// already-selected map here.
if (mapSelectEl.value) load(mapSelectEl.value, { refit: true });

// ------------------------------------------------------------------ loop --

const _v = new THREE.Vector3();

renderer.setAnimationLoop(() => {
    timer.update();
    const t = timer.getElapsed();
    for (const o of orbits) {
        const a = o.phase + t * o.speed;
        _v.set(Math.cos(a) * o.radius, 0, Math.sin(a) * o.radius).applyEuler(o.euler);
        o.mesh.position.copy(o.center).add(_v);
        o.label.position.copy(o.mesh.position).add(new THREE.Vector3(0, 0.62, 0));
    }
    controls.update();
    renderer.render(scene, camera);
});

// ------------------------------------------------------------------ probe --

// Test/inspection API: real counts and a way to aim synthetic pointer events.
window.ariadneTree3d = {
    get currentSlug() { return currentSlug; },
    get assetColors() { return { ...assetColors }; },
    getStats() {
        return {
            slug: currentSlug,
            spheres: pickables.filter((o) => o.userData.kind === 'node').length,
            links: pickables.filter((o) => o.userData.kind === 'link' && o.isLine).length,
            assets: pickables.filter((o) => o.userData.kind === 'asset').length,
            drawCalls: renderer.info.render.calls,
            geometries: renderer.info.memory.geometries,
            textures: renderer.info.memory.textures,
            fpsTimer: Math.round(timer.getElapsed() * 10) / 10,
            camPos: camera.position.toArray().map((v) => Math.round(v * 100) / 100)
        };
    },
    // Per-link render state, so a test can assert hidden links render dimmed.
    linkStates() {
        return pickables.filter((o) => o.userData.kind === 'link' && o.isLine).map((o) => ({
            label: o.userData.link.label,
            hidden: !!o.userData.link.hidden,
            opacity: o.material.opacity,
            color: '#' + o.material.color.getHexString()
        }));
    },
    // Client-space position of the first pickable of a kind, so a test can
    // dispatch a real pointermove and exercise the raycast+tooltip path.
    projectFirst(kind) {
        const obj = pickables.find((o) => o.userData.kind === kind);
        if (!obj) return null;
        let world;
        if (obj.isLine) {
            const p = obj.geometry.attributes.position;
            world = new THREE.Vector3().fromBufferAttribute(p, 0).lerp(
                new THREE.Vector3().fromBufferAttribute(p, 1), 0.5);
        } else {
            world = obj.getWorldPosition(new THREE.Vector3());
        }
        const ndc = world.project(camera);
        const rect = canvas.getBoundingClientRect();
        return {
            x: rect.left + (ndc.x * 0.5 + 0.5) * rect.width,
            y: rect.top + (-ndc.y * 0.5 + 0.5) * rect.height,
            label: obj.userData.kind === 'node' ? nodeLabel(obj.userData.node)
                : obj.userData.kind === 'link' ? obj.userData.link.label
                : assetLabel(obj.userData.asset)
        };
    }
};

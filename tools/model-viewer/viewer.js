import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { McAssets } from './mcmodel.js';

// Block ids per wood: ids are <wood>_feeder.
const WOODS = ['oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak', 'mangrove', 'cherry', 'bamboo', 'crimson', 'warped'];
const feederId = w => `animalfeeders:${w}_feeder`;
const fenceId = w => `minecraft:${w}_fence`;

const assets = new McAssets({
  minecraft: 'vanilla/assets/minecraft/',
  animalfeeders: '../../src/main/resources/assets/tradewind_animal_feeders/',
});

// ---- layouts: cells on the y=0 layer; feeders face south (front toward +z, the inside of the pen) ----
const CW = { north: 'east', east: 'south', south: 'west', west: 'north' };
const STEP = { north: [0, -1], south: [0, 1], east: [1, 0], west: [-1, 0] };
function double(cells, x, z, facing) { // the LEFT half at (x,z), the RIGHT half on its clockwise side
  const [dx, dz] = STEP[CW[facing]];
  cells.push({ kind: 'feeder', x, z, facing, type: 'left' });
  cells.push({ kind: 'feeder', x: x + dx, z: z + dz, facing, type: 'right' });
}
const LAYOUTS = {
  fenceline: {
    label: 'Fenceline: fence, double trough, fence, single trough, fence',
    build() {
      const c = [];
      for (const x of [-7, -6, -5, -2, -1, 1, 2, 3, 4]) c.push({ kind: 'fence', x, z: 0 });
      double(c, -3, 0, 'south'); // south-facing: clockwise is west, so the RIGHT half is at x=-4
      c.push({ kind: 'feeder', x: 0, z: 0, facing: 'south', type: 'single' });
      for (const z of [1, 2, 3, 4]) { c.push({ kind: 'fence', x: -7, z }); c.push({ kind: 'fence', x: 4, z }); }
      return c;
    },
  },
  single: { label: 'Single trough (type=single)', build: () => [{ kind: 'feeder', x: 0, z: 0, facing: 'south', type: 'single' }] },
  double: { label: 'Double trough (type=left + type=right)', build() { const c = []; double(c, 1, 0, 'south'); return c; } },
  both: {
    label: 'Single and double side by side, no fence',
    build() { const c = [{ kind: 'feeder', x: -2, z: 0, facing: 'south', type: 'single' }]; double(c, 1, 0, 'south'); return c; },
  },
};

// ---- three.js scene ----
const stage = document.getElementById('stage');
const renderer = new THREE.WebGLRenderer({ antialias: true, preserveDrawingBuffer: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
renderer.outputColorSpace = THREE.SRGBColorSpace;
stage.appendChild(renderer.domElement);
const scene = new THREE.Scene();
scene.background = new THREE.Color(0x87a9d8);
const camera = new THREE.PerspectiveCamera(45, 1, 0.05, 200);
const controls = new OrbitControls(camera, renderer.domElement);
controls.enableDamping = true;

const ground = (() => {
  const t = new THREE.TextureLoader().load(assets.url('minecraft:block/grass_block_top', 'textures', '.png'));
  t.wrapS = t.wrapT = THREE.RepeatWrapping;
  t.repeat.set(40, 40);
  t.magFilter = t.minFilter = THREE.NearestFilter;
  t.generateMipmaps = false;
  t.colorSpace = THREE.SRGBColorSpace;
  const m = new THREE.Mesh(new THREE.PlaneGeometry(40, 40), new THREE.MeshBasicMaterial({ map: t, color: 0x7fb238 }));
  m.rotation.x = -Math.PI / 2;
  return m;
})();
scene.add(ground);

const world = new THREE.Group();
const overlay = new THREE.Group(); // studio overlay: collision boxes
scene.add(world, overlay);

const state = { wood: 'oak', fill: 2, layout: 'fenceline', collision: false };
let homeView = null;

function collisionBox(x0, y0, z0, x1, y1, z1, color, opacity) {
  const g = new THREE.Group();
  const geo = new THREE.BoxGeometry(x1 - x0, y1 - y0, z1 - z0);
  const fill = new THREE.Mesh(geo, new THREE.MeshBasicMaterial({ color, transparent: true, opacity, depthWrite: false }));
  const edges = new THREE.LineSegments(new THREE.EdgesGeometry(geo), new THREE.LineBasicMaterial({ color }));
  g.add(fill, edges);
  g.position.set((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2);
  return g;
}

let buildSeq = 0;
async function rebuild() {
  const seq = ++buildSeq;
  const cells = LAYOUTS[state.layout].build();
  const at = new Map(cells.map(c => [`${c.x},${c.z}`, c]));
  const connects = (x, z) => at.has(`${x},${z}`); // fences connect to fences and to feeders (every feeder face is sturdy)
  const blocks = await Promise.all(cells.map(async c => {
    const g = c.kind === 'fence'
      ? await assets.block(fenceId(state.wood), {
          north: connects(c.x, c.z - 1), south: connects(c.x, c.z + 1), east: connects(c.x + 1, c.z), west: connects(c.x - 1, c.z), waterlogged: false,
        })
      : await assets.block(feederId(state.wood), { facing: c.facing, type: c.type, fill_level: state.fill });
    g.position.set(c.x, 0, c.z);
    return g;
  }));
  if (seq !== buildSeq) return;
  world.clear();
  overlay.clear();
  blocks.forEach(b => world.add(b));
  for (const c of cells) {
    if (c.kind === 'feeder') {
      overlay.add(collisionBox(c.x, 0, c.z, c.x + 1, 1.5, c.z + 1, 0xff3b30, 0.12)); // FeederBlock COLLISION: 16x24x16
    } else {
      // vanilla fence collision: 4x24x4 post plus 2-wide arms toward connected neighbours (shown for comparison)
      overlay.add(collisionBox(c.x + 6 / 16, 0, c.z + 6 / 16, c.x + 10 / 16, 1.5, c.z + 10 / 16, 0x2f7bff, 0.10));
      if (connects(c.x, c.z - 1)) overlay.add(collisionBox(c.x + 7 / 16, 0, c.z, c.x + 9 / 16, 1.5, c.z + 6 / 16, 0x2f7bff, 0.10));
      if (connects(c.x, c.z + 1)) overlay.add(collisionBox(c.x + 7 / 16, 0, c.z + 10 / 16, c.x + 9 / 16, 1.5, c.z + 1, 0x2f7bff, 0.10));
      if (connects(c.x - 1, c.z)) overlay.add(collisionBox(c.x, 0, c.z + 7 / 16, c.x + 6 / 16, 1.5, c.z + 9 / 16, 0x2f7bff, 0.10));
      if (connects(c.x + 1, c.z)) overlay.add(collisionBox(c.x + 10 / 16, 0, c.z + 7 / 16, c.x + 1, 1.5, c.z + 9 / 16, 0x2f7bff, 0.10));
    }
  }
  overlay.visible = state.collision;
  const box = new THREE.Box3().setFromObject(world);
  const center = box.getCenter(new THREE.Vector3());
  const size = box.getSize(new THREE.Vector3()).length();
  homeView = { target: center, pos: center.clone().add(new THREE.Vector3(0.45, 0.8, 1).normalize().multiplyScalar(Math.max(2.6, size * 0.72))) };
  if (!rebuild.done) { resetView(); rebuild.done = true; }
  document.getElementById('caption').textContent =
    `${LAYOUTS[state.layout].label} · ${feederId(state.wood)} · fill_level=${state.fill}`;
  document.body.dataset.ready = String(seq);
}

// For scripted screenshots: window.__view([x,y,z] camera, [x,y,z] target)
window.__view = (pos, target) => { camera.position.set(...pos); controls.target.set(...target); controls.update(); };

function resetView() {
  if (!homeView) return;
  controls.target.copy(homeView.target);
  camera.position.copy(homeView.pos);
  controls.update();
}

// ---- UI ----
const woodSel = document.getElementById('wood');
WOODS.forEach(w => woodSel.add(new Option(w.replace('_', ' '), w)));
woodSel.addEventListener('change', () => { state.wood = woodSel.value; rebuild(); });
const layoutSel = document.getElementById('layout');
Object.entries(LAYOUTS).forEach(([k, v]) => layoutSel.add(new Option(v.label, k)));
layoutSel.addEventListener('change', () => { state.layout = layoutSel.value; rebuild.done = false; rebuild(); });
const fillBtns = [...document.querySelectorAll('[data-fill]')];
function setFill(n) {
  state.fill = n;
  fillBtns.forEach(b => b.setAttribute('aria-pressed', String(Number(b.dataset.fill) === n)));
  rebuild();
}
fillBtns.forEach(b => b.addEventListener('click', () => setFill(Number(b.dataset.fill))));
const colChk = document.getElementById('collision');
function setCollision(on) {
  state.collision = on;
  colChk.checked = on;
  overlay.visible = on;
  document.getElementById('overlay-badge').hidden = !on;
}
colChk.addEventListener('change', () => setCollision(colChk.checked));
document.getElementById('reset').addEventListener('click', resetView);

window.addEventListener('keydown', e => {
  const t = e.target;
  if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.tagName === 'SELECT' || t.isContentEditable)) {
    if (e.key === 'Escape') t.blur();
    return;
  }
  if (e.metaKey || e.ctrlKey || e.altKey) return;
  if (e.key === 'Escape') { resetView(); e.preventDefault(); }
  else if (/^[0-3]$/.test(e.key)) { setFill(Number(e.key)); e.preventDefault(); }
  else if (e.key === 'c' || e.key === 'C') { setCollision(!state.collision); e.preventDefault(); }
});

// URL params (for screenshots): ?wood=spruce&fill=3&layout=double&collision=1
const q = new URLSearchParams(location.search);
if (WOODS.includes(q.get('wood'))) state.wood = q.get('wood');
if (/^[0-3]$/.test(q.get('fill') || '')) state.fill = Number(q.get('fill'));
if (LAYOUTS[q.get('layout')]) state.layout = q.get('layout');
woodSel.value = state.wood;
layoutSel.value = state.layout;
fillBtns.forEach(b => b.setAttribute('aria-pressed', String(Number(b.dataset.fill) === state.fill)));
setCollision(q.get('collision') === '1');

function resize() {
  const w = stage.clientWidth, h = stage.clientHeight;
  renderer.setSize(w, h, false);
  camera.aspect = w / Math.max(h, 1);
  camera.updateProjectionMatrix();
}
new ResizeObserver(resize).observe(stage);
resize();
renderer.setAnimationLoop(() => { controls.update(); renderer.render(scene, camera); });
rebuild().catch(err => {
  document.getElementById('caption').textContent = `Error: ${err.message}. Did you run ./extract-vanilla.sh?`;
  console.error(err);
});

// Minimal Minecraft Java block model -> three.js mesh builder, written for this viewer.
// Supports: parent chains, texture variables (#name), elements with from/to, per-face uv (or auto uv), face uv
// rotation, element rotation (origin/axis/angle), blockstate "variants" and "multipart" (when/OR), variant x/y
// rotation and uvlock (for y rotations, enough for fences). Not supported: rescale, tintindex, animated textures,
// display transforms, item models. Shading copies vanilla's fixed per-direction face brightness (no lighting).
import * as THREE from 'three';

const SHADE = { up: 1.0, down: 0.5, north: 0.8, south: 0.8, east: 0.6, west: 0.6 };

export class McAssets {
  /** roots: { minecraft: 'vanilla/assets/minecraft/', animalfeederplus: '../../src/main/resources/assets/animalfeederplus/' } */
  constructor(roots) {
    this.roots = roots;
    this.json = new Map();
    this.textures = new Map();
    this.loader = new THREE.TextureLoader();
  }

  url(id, kind, ext) {
    const [ns, path] = id.includes(':') ? id.split(':') : ['minecraft', id];
    const root = this.roots[ns];
    if (!root) throw new Error(`no asset root for namespace ${ns}`);
    return `${root}${kind}/${path}${ext}`;
  }

  async getJson(url) {
    if (!this.json.has(url)) {
      this.json.set(url, fetch(url, { cache: 'no-store' }).then(r => {
        if (!r.ok) throw new Error(`${r.status} ${url}`);
        return r.json();
      }));
    }
    return this.json.get(url);
  }

  /** Resolve a model id to { elements, textures } with the parent chain flattened. */
  async model(id) {
    const chain = [];
    let cur = id;
    while (cur) {
      if (cur.startsWith('builtin/')) break;
      const m = await this.getJson(this.url(cur, 'models', '.json'));
      chain.push(m);
      cur = m.parent;
    }
    const textures = {};
    let elements = null;
    for (let i = chain.length - 1; i >= 0; i--) Object.assign(textures, chain[i].textures || {});
    for (const m of chain) if (m.elements) { elements = m.elements; break; }
    return { elements: elements || [], textures };
  }

  resolveTexture(textures, ref) {
    let r = ref;
    for (let i = 0; i < 16 && r && r.startsWith('#'); i++) r = textures[r.slice(1)];
    return r && !r.startsWith('#') ? r : null;
  }

  texture(id) {
    if (!this.textures.has(id)) {
      const t = this.loader.load(this.url(id, 'textures', '.png'));
      t.magFilter = THREE.NearestFilter;
      t.minFilter = THREE.NearestFilter;
      t.generateMipmaps = false;
      t.colorSpace = THREE.SRGBColorSpace;
      this.textures.set(id, t);
    }
    return this.textures.get(id);
  }

  /** Models (with x/y/uvlock) that a blockstate file applies for the given properties. */
  async stateModels(blockId, props) {
    const bs = await this.getJson(this.url(blockId, 'blockstates', '.json'));
    const pick = a => (Array.isArray(a) ? a[0] : a);
    if (bs.variants) {
      for (const [key, v] of Object.entries(bs.variants)) {
        if (key === '' || key.split(',').every(kv => { const [k, val] = kv.split('='); return String(props[k]) === val; })) return [pick(v)];
      }
      throw new Error(`no variant of ${blockId} matches ${JSON.stringify(props)}`);
    }
    const test = w => {
      if (!w) return true;
      if (w.OR) return w.OR.some(test);
      if (w.AND) return w.AND.every(test);
      return Object.entries(w).every(([k, v]) => String(v).split('|').includes(String(props[k])));
    };
    return bs.multipart.filter(p => test(p.when)).map(p => pick(p.apply));
  }

  /** A THREE.Group with the block at its local origin (block occupies 0..1 on each axis). */
  async block(blockId, props) {
    const group = new THREE.Group();
    for (const v of await this.stateModels(blockId, props)) group.add(await this.modelMesh(v.model, v.x || 0, v.y || 0, !!v.uvlock));
    return group;
  }

  async modelMesh(modelId, rx, ry, uvlock) {
    const { elements, textures } = await this.model(modelId);
    const byTex = new Map(); // texture id -> {pos, uv, col, idx}
    const rot = new THREE.Matrix4()
      .makeTranslation(8, 8, 8)
      .multiply(new THREE.Matrix4().makeRotationY(-ry * Math.PI / 180))
      .multiply(new THREE.Matrix4().makeRotationX(-rx * Math.PI / 180))
      .multiply(new THREE.Matrix4().makeTranslation(-8, -8, -8));
    for (const el of elements) {
      const elRot = elementMatrix(el.rotation);
      for (const [dir, face] of Object.entries(el.faces || {})) {
        const texId = this.resolveTexture(textures, face.texture);
        if (!texId) continue;
        if (!byTex.has(texId)) byTex.set(texId, { pos: [], uv: [], col: [], idx: [] });
        addFace(byTex.get(texId), el, dir, face, elRot, rot, uvlock);
      }
    }
    const g = new THREE.Group();
    for (const [texId, b] of byTex) {
      const geo = new THREE.BufferGeometry();
      geo.setAttribute('position', new THREE.Float32BufferAttribute(b.pos, 3));
      geo.setAttribute('uv', new THREE.Float32BufferAttribute(b.uv, 2));
      geo.setAttribute('color', new THREE.Float32BufferAttribute(b.col, 3));
      geo.setIndex(b.idx);
      const mat = new THREE.MeshBasicMaterial({ map: this.texture(texId), vertexColors: true, alphaTest: 0.1 });
      const mesh = new THREE.Mesh(geo, mat);
      mesh.userData.texture = texId;
      g.add(mesh);
    }
    return g;
  }
}

function elementMatrix(r) {
  if (!r || !r.angle) return null;
  const o = new THREE.Vector3(...r.origin);
  const a = r.angle * Math.PI / 180;
  const m = r.axis === 'x' ? new THREE.Matrix4().makeRotationX(a)
    : r.axis === 'y' ? new THREE.Matrix4().makeRotationY(a) : new THREE.Matrix4().makeRotationZ(a);
  return new THREE.Matrix4().makeTranslation(o.x, o.y, o.z).multiply(m).multiply(new THREE.Matrix4().makeTranslation(-o.x, -o.y, -o.z));
}

// Corners of each face as seen from outside: top-left, top-right, bottom-right, bottom-left (texture u0v0 at top-left).
function corners(dir, [x1, y1, z1], [x2, y2, z2]) {
  switch (dir) {
    case 'north': return [[x2, y2, z1], [x1, y2, z1], [x1, y1, z1], [x2, y1, z1]];
    case 'south': return [[x1, y2, z2], [x2, y2, z2], [x2, y1, z2], [x1, y1, z2]];
    case 'west': return [[x1, y2, z1], [x1, y2, z2], [x1, y1, z2], [x1, y1, z1]];
    case 'east': return [[x2, y2, z2], [x2, y2, z1], [x2, y1, z1], [x2, y1, z2]];
    case 'up': return [[x1, y2, z1], [x2, y2, z1], [x2, y2, z2], [x1, y2, z2]];
    case 'down': return [[x1, y1, z2], [x2, y1, z2], [x2, y1, z1], [x1, y1, z1]];
  }
}

// Vanilla's automatic uv for a face with no "uv" (also used for uvlock, on world-space positions).
function autoUv(dir, [x, y, z]) {
  switch (dir) {
    case 'north': return [16 - x, 16 - y];
    case 'south': return [x, 16 - y];
    case 'west': return [z, 16 - y];
    case 'east': return [16 - z, 16 - y];
    case 'up': return [x, z];
    case 'down': return [x, 16 - z];
  }
}

function dirOf(n) {
  const ax = Math.abs(n.x), ay = Math.abs(n.y), az = Math.abs(n.z);
  if (ay >= ax && ay >= az) return n.y > 0 ? 'up' : 'down';
  if (ax >= az) return n.x > 0 ? 'east' : 'west';
  return n.z > 0 ? 'south' : 'north';
}

function addFace(b, el, dir, face, elRot, rot, uvlock) {
  const cs = corners(dir, el.from, el.to);
  let uvs;
  if (face.uv) {
    const [u0, v0, u1, v1] = face.uv;
    uvs = [[u0, v0], [u1, v0], [u1, v1], [u0, v1]];
  } else {
    uvs = [autoUv(dir, cs[0]), autoUv(dir, cs[1]), autoUv(dir, cs[2]), autoUv(dir, cs[3])];
  }
  const r = ((face.rotation || 0) / 90) % 4;
  if (r) uvs = uvs.map((_, i) => uvs[(i + 4 - r) % 4]);
  const world = cs.map(c => {
    const v = new THREE.Vector3(...c);
    if (elRot) v.applyMatrix4(elRot);
    return v.applyMatrix4(rot);
  });
  const n = new THREE.Vector3().subVectors(world[3], world[0]).cross(new THREE.Vector3().subVectors(world[1], world[0])).normalize();
  const wdir = dirOf(n);
  if (uvlock) uvs = world.map(v => autoUv(wdir, [v.x, v.y, v.z]));
  const shade = SHADE[wdir];
  const base = b.pos.length / 3;
  for (let i = 0; i < 4; i++) {
    b.pos.push(world[i].x / 16, world[i].y / 16, world[i].z / 16);
    b.uv.push(uvs[i][0] / 16, 1 - uvs[i][1] / 16);
    b.col.push(shade, shade, shade);
  }
  // corners are TL, TR, BR, BL seen from outside -> CCW triangles TL-BL-BR, TL-BR-TR
  b.idx.push(base, base + 3, base + 2, base, base + 2, base + 1);
}

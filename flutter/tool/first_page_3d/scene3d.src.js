// 3D scenes of the website's first page. Built into web/first_page/scene3d.js, see README.md.
import * as T from 'three';
import { RoundedBoxGeometry } from 'three/examples/jsm/geometries/RoundedBoxGeometry.js';
import { RoomEnvironment } from 'three/examples/jsm/environments/RoomEnvironment.js';

// Colours per theme. main/deep = brand, hot = accent, sky = soft light.
const THEMES = {
  blue: { glass: 0x4f95ff, main: 0x1257e0, deep: 0x0b2f86, soft: 0xbcd7ff, hot: 0xffa81f, tower: 0x2f73f0, liquid: [[0.88, 0.94, 1], [0.56, 0.75, 1], [1, 1, 1]], abyss: [[0.03, 0.20, 0.62], [0.015, 0.09, 0.33], [0.25, 0.55, 1]] },
  night: { glass: 0x2fd6c4, main: 0x16b8a6, deep: 0x0b3f3b, soft: 0x274a52, hot: 0xffb23e, tower: 0x1f8f86, liquid: [[0.055, 0.10, 0.12], [0.03, 0.22, 0.23], [0.14, 0.50, 0.48]], abyss: [[0.02, 0.16, 0.17], [0.01, 0.06, 0.07], [0.15, 0.75, 0.68]] },
};

const mat = (c, o = {}) => new T.MeshPhysicalMaterial({ color: c, roughness: 0.42, metalness: 0, clearcoat: 0.55, clearcoatRoughness: 0.25, ...o });
const glassMat = (c, o = {}) => new T.ShaderMaterial({ transparent: true, depthWrite: false, uniforms: { c: { value: new T.Color(c) }, d: { value: o.deep === undefined ? 0.2 : o.deep }, l: { value: new T.Vector3(-0.42, 0.78, 0.46).normalize() } }, vertexShader: 'varying vec3 n,p;void main(){vec4 q=modelViewMatrix*vec4(position,1.);p=-q.xyz;n=normalMatrix*normal;gl_Position=projectionMatrix*q;}', fragmentShader: `varying vec3 n,p;uniform vec3 c,l;uniform float d;void main(){vec3 N=normalize(n),V=normalize(p);float f=pow(1.-abs(dot(N,V)),2.2);vec3 H=normalize(l+V);float s=pow(max(dot(N,H),0.),120.),w=smoothstep(.55,.95,N.y)*.16,b=pow(max(dot(N,normalize(vec3(.5,-.7,.5))),0.),3.);
vec3 o=mix(c,vec3(1.),clamp(f*.75+s+w,0.,1.));o+=c*b*.35;gl_FragColor=vec4(o,clamp(d+f*.62+s+b*.22+w,0.,1.));}` });
const softGlass = (c, a = 0.4) => new T.MeshPhysicalMaterial({ color: c, transparent: true, opacity: a, roughness: 0.05, clearcoat: 1, envMapIntensity: 1.8, depthWrite: false });
const add = (g, geo, m, x = 0, y = 0, z = 0, sh = true) => { const o = new T.Mesh(geo, m); o.position.set(x, y, z); o.castShadow = sh; o.receiveShadow = true; g.add(o); return o; };
const box = (g, w, h, d, m, x, y, z, r = 0.06) => add(g, new RoundedBoxGeometry(w, h, d, 3, Math.min(r, w / 2.1, h / 2.1, d / 2.1)), m, x, y, z);
const cyl = (g, a, b, h, m, x, y, z, n = 28) => add(g, new T.CylinderGeometry(a, b, h, n), m, x, y, z);
const ball = (g, r, m, x, y, z) => add(g, new T.SphereGeometry(r, 28, 20), m, x, y, z);

function pin(c, s = 1) {
  const g = new T.Group(), pts = [];
  for (let i = 0; i <= 26; i++) { const a = i / 26; pts.push(a < 0.55 ? new T.Vector2(0.42 * Math.pow(a / 0.55, 0.85), a * 1.27) : new T.Vector2(0.42 * Math.cos(((a - 0.55) / 0.45) * Math.PI / 2), 0.7 + 0.42 * Math.sin(((a - 0.55) / 0.45) * Math.PI / 2))); }
  add(g, new T.LatheGeometry(pts, 36), mat(c, { roughness: 0.16, clearcoat: 1 }));
  ball(g, 0.17, mat(0xffffff), 0, 0.72, 0.31);
  g.scale.setScalar(s); return g;
}
function tree(g, x, y, z, s = 1) {
  const t = new T.Group(); t.position.set(x, y, z); t.scale.setScalar(s); g.add(t);
  cyl(t, 0.05, 0.07, 0.4, mat(0x7a5a41), 0, 0.2, 0);
  ball(t, 0.3, mat(0x2f9e5b, { roughness: 0.75, clearcoat: 0.1 }), 0, 0.6, 0); ball(t, 0.22, mat(0x43b76c, { roughness: 0.75, clearcoat: 0.1 }), 0.17, 0.75, 0.08); ball(t, 0.19, mat(0x268a4d, { roughness: 0.75, clearcoat: 0.1 }), -0.17, 0.68, 0.12);
  return t;
}
function tower(g, x, z, w, h, d, c, night, y0 = 0) {
  box(g, w, h, d, mat(c), x, y0 + h / 2, z, 0.07);
  const lit = new T.MeshStandardMaterial({ color: 0xfff0c4, emissive: 0xffd98a, emissiveIntensity: night ? 1.5 : 0.35, roughness: 0.3 });
  const pane = new T.MeshPhysicalMaterial({ color: 0xdcefff, roughness: 0.08, clearcoat: 1, emissive: 0x9cc8ff, emissiveIntensity: night ? 0.05 : 0.12 });
  const nx = Math.max(2, Math.round(w / 0.3)), ny = Math.max(2, Math.round(h / 0.36)), nz = Math.max(2, Math.round(d / 0.3));
  const A = [], B = [], o = new T.Object3D();
  const put = (px, py, pz, ry, k) => { o.position.set(px, py, pz); o.rotation.y = ry; o.updateMatrix(); (k % 5 === 0 || k % 7 === 3 ? A : B).push(o.matrix.clone()); };
  let k = Math.round(x * 13 + z * 7 + 50);
  for (let j = 0; j < ny; j++) { const py = y0 + 0.26 + j * ((h - 0.42) / (ny - 1)); for (let i = 0; i < nx; i++) put(x - w / 2 + (i + 0.5) * (w / nx), py, z + d / 2 + 0.003, 0, k++); for (let i = 0; i < nz; i++) put(x + w / 2 + 0.003, py, z - d / 2 + (i + 0.5) * (d / nz), Math.PI / 2, k++); }
  const geo = new RoundedBoxGeometry(0.15, 0.19, 0.03, 2, 0.02);
  [[A, lit], [B, pane]].forEach(([l, m]) => { const im = new T.InstancedMesh(geo, m, l.length); l.forEach((q, i) => im.setMatrixAt(i, q)); g.add(im); });
  box(g, w * 0.4, 0.12, d * 0.4, mat(0xf4f6fa), x, y0 + h + 0.06, z, 0.03);
}
function lamp(g, x, y, z, s = 1, ry = 0) {
  const l = new T.Group(); l.position.set(x, y, z); l.rotation.y = ry; l.scale.setScalar(s); g.add(l);
  const m = mat(0x39424f, { metalness: 0.4 });
  cyl(l, 0.09, 0.12, 0.1, m, 0, 0.05, 0); cyl(l, 0.035, 0.05, 1.7, m, 0, 0.9, 0);
  const c = new T.CatmullRomCurve3([new T.Vector3(0, 1.72, 0), new T.Vector3(0.03, 1.92, 0), new T.Vector3(0.2, 2.02, 0), new T.Vector3(0.48, 2.0, 0)]);
  add(l, new T.TubeGeometry(c, 20, 0.035, 10), m);
  box(l, 0.36, 0.07, 0.17, m, 0.56, 1.98, 0, 0.03);
  const bulb = new T.MeshStandardMaterial({ color: 0xfff3cf, emissive: 0xffcf6b, emissiveIntensity: 2.4 });
  box(l, 0.28, 0.03, 0.12, bulb, 0.56, 1.935, 0, 0.01);
  const cone = add(l, new T.ConeGeometry(0.62, 1.8, 28, 1, true), new T.MeshBasicMaterial({ color: 0xffdf95, transparent: true, opacity: 0.13, side: T.DoubleSide, depthWrite: false }), 0.56, 1.03, 0, false);
  cone.receiveShadow = false;
  return { bulb, cone: cone.material };
}
function pothole(g, x, y, z, s = 1) {
  const p = new T.Group(); p.position.set(x, y, z); p.scale.setScalar(s); g.add(p);
  const shape = (r, k) => { const q = new T.Shape(); for (let i = 0; i <= 40; i++) { const a = (i / 40) * Math.PI * 2, v = r * (1 + 0.12 * Math.sin(a * 3 + k) + 0.07 * Math.sin(a * 7 + k * 2)); i ? q.lineTo(Math.cos(a) * v * 1.35, Math.sin(a) * v) : q.moveTo(Math.cos(a) * v * 1.35, Math.sin(a) * v); } return q; };
  [[0.5, 0x6a717c, 0.006], [0.41, 0x2a2e35, 0.012], [0.31, 0x14161a, 0.018]].forEach(([r, c, h], i) => { const m = add(p, new T.ShapeGeometry(shape(r, 1 + i * 0.3)), mat(c, { roughness: 0.95, clearcoat: 0 }), 0, h, 0, false); m.rotation.x = -Math.PI / 2; });
  const w = add(p, new T.ShapeGeometry(shape(0.2, 2)), mat(0x5f8fb8, { roughness: 0.03, clearcoat: 1 }), 0.05, 0.024, 0.04, false); w.rotation.x = -Math.PI / 2;
  for (let i = 0; i < 9; i++) { const a = i * 2.3, r = 0.5 + (i % 3) * 0.08; const st = add(p, new T.DodecahedronGeometry(0.035 + (i % 3) * 0.018), mat(0x59606b, { roughness: 0.9, clearcoat: 0 }), Math.cos(a) * r * 1.35, 0.03, Math.sin(a) * r); st.rotation.set(i, i * 2, 0); }
  return p;
}
function car(c) {
  const g = new T.Group(), b = mat(c, { roughness: 0.18, clearcoat: 1 }), gl = mat(0x1c2b40, { roughness: 0.05, clearcoat: 1 });
  box(g, 1.0, 0.22, 0.48, b, 0, 0.22, 0, 0.1); box(g, 0.56, 0.22, 0.42, gl, -0.05, 0.41, 0, 0.09); box(g, 0.44, 0.05, 0.38, b, -0.05, 0.53, 0, 0.02);
  [[0.31, 0.24], [-0.31, 0.24], [0.31, -0.24], [-0.31, -0.24]].forEach(([x, z]) => { const w = cyl(g, 0.115, 0.115, 0.08, mat(0x16181c, { roughness: 0.8 }), x, 0.115, z); w.rotation.x = Math.PI / 2; const h = cyl(g, 0.055, 0.055, 0.085, mat(0xdfe5ee, { metalness: 0.6 }), x, 0.115, z); h.rotation.x = Math.PI / 2; });
  const hl = new T.MeshStandardMaterial({ color: 0xffffff, emissive: 0xfff2c8, emissiveIntensity: 1.6 }), tl = new T.MeshStandardMaterial({ color: 0xff4a3d, emissive: 0xff2c1f, emissiveIntensity: 1.2 });
  [0.15, -0.15].forEach((z) => { box(g, 0.03, 0.06, 0.09, hl, 0.5, 0.25, z, 0.01); box(g, 0.03, 0.06, 0.09, tl, -0.5, 0.25, z, 0.01); });
  return g;
}
function brackets(c, s = 0.8) {
  const g = new T.Group(), m = new T.MeshStandardMaterial({ color: c, emissive: c, emissiveIntensity: 0.7 });
  [[1, 1], [1, -1], [-1, 1], [-1, -1]].forEach(([a, b]) => { box(g, 0.26, 0.035, 0.035, m, a * (s - 0.13), 0, b * s * 0.78, 0.012); box(g, 0.035, 0.035, 0.26, m, a * s, 0, b * (s * 0.78 - 0.13), 0.012); });
  return g;
}
function ring(c) { const m = new T.MeshBasicMaterial({ color: c, transparent: true, opacity: 0.6, side: T.DoubleSide, depthWrite: false }); const r = new T.Mesh(new T.RingGeometry(0.86, 1, 56), m); r.rotation.x = -Math.PI / 2; return r; }
function person(g, x, y, z, c, s = 1) { const p = new T.Group(); p.position.set(x, y, z); p.scale.setScalar(s); g.add(p); add(p, new T.CapsuleGeometry(0.09, 0.2, 6, 14), mat(c), 0, 0.2, 0); ball(p, 0.085, mat(0x9a6a48), 0, 0.46, 0); cyl(p, 0.09, 0.09, 0.05, mat(0x20242c), 0, 0.53, 0); return p; }

// ---------- scenes ----------
function stage(th, night, o = {}) {
  const s = new T.Scene();
  s.add(new T.HemisphereLight(0xffffff, th.soft, night ? 0.95 : 0.62));
  const k = new T.DirectionalLight(night ? 0xbfe9ff : 0xfff4e2, night ? 1.5 : 2.15); k.position.set(-4, 8, 5); k.castShadow = true; k.shadow.mapSize.set(o.big ? 2048 : 512, o.big ? 2048 : 512);
  const r = o.big ? 7.5 : 2; Object.assign(k.shadow.camera, { left: -r, right: r, top: r, bottom: -r, near: 1, far: 22 }); k.shadow.bias = -0.0006; k.shadow.normalBias = 0.025; k.shadow.radius = 5; s.add(k);
  const f = new T.DirectionalLight(th.hot, 0.5); f.position.set(6, 3, -4); s.add(f);
  return s;
}
function city(th, night) {
  const s = stage(th, night, { big: true }), w = new T.Group(); s.add(w);
  add(w, new RoundedBoxGeometry(10.6, 0.75, 7.4, 6, 0.34), glassMat(th.glass, { deep: 0.42 }), 0, -0.5, 0, false);
  const land = night ? 0x2b3c44 : 0xe9eef6; box(w, 10.1, 0.16, 6.9, mat(land, { roughness: 0.7 }), 0, -0.05, 0, 0.07);
  const Y = 0.035, road = mat(night ? 0x20272e : 0x4a525f, { roughness: 0.85, clearcoat: 0.05 }), white = mat(0xffffff, { roughness: 0.6 });
  box(w, 10.1, 0.05, 1.7, road, 0, Y, 2.05, 0.02); box(w, 1.35, 0.05, 2.5, road, 2.35, Y, 0.1, 0.02);
  for (let i = 0; i < 10; i++) box(w, 0.5, 0.01, 0.06, white, -4.6 + i * 1.03, Y + 0.03, 2.05, 0.004);
  for (let i = 0; i < 6; i++) box(w, 0.13, 0.01, 0.62, white, -0.35 + i * 0.22, Y + 0.031, 1.55 + (i % 1), 0.004);
  const lawn = mat(night ? 0x1f5a41 : 0x8fd3a0, { roughness: 0.9, clearcoat: 0 });
  box(w, 4.2, 0.05, 2.7, lawn, -2.85, Y, -1.85, 0.04); box(w, 5, 0.05, 2.4, lawn, 2.4, Y, -2.1, 0.04); box(w, 10, 0.04, 0.42, lawn, 0, Y, 3.2, 0.04);
  // city side
  tower(w, -4.1, -1.9, 1.2, 2.5, 1.2, night ? 0x4a6572 : 0xf2f5fa, night); tower(w, -2.55, -2.3, 1.15, 3.35, 1.1, th.tower, night); tower(w, -1.15, -2.0, 1.0, 1.9, 1.1, night ? 0x5b747f : 0xffe2b8, night);
  // shop
  box(w, 1.5, 0.8, 0.9, mat(0xffffff), -3.3, 0.42, 0.15, 0.05); box(w, 1.1, 0.42, 0.04, mat(0x8fc4ff, { roughness: 0.05, clearcoat: 1 }), -3.42, 0.42, 0.61, 0.02); box(w, 0.24, 0.55, 0.04, mat(0x39424f), -2.72, 0.32, 0.61, 0.02);
  for (let i = 0; i < 7; i++) { const a = box(w, 0.215, 0.05, 0.42, mat(i % 2 ? 0xffffff : th.hot), -3.95 + i * 0.217, 0.86, 0.74, 0.02); a.rotation.x = 0.36; }
  tree(w, -1.9, 0.05, 0.35, 1.1); tree(w, -0.7, 0.05, -0.55, 1.25); tree(w, -4.6, 0.05, 0.35, 0.9); tree(w, 4.65, 0.05, 0.75, 1.0); tree(w, 0.85, 0.05, -1.2, 1.05);
  [-3.9, -0.9, 1.4, 4.4].forEach((x, i) => tree(w, x, 0.05, 3.2, 0.55 + (i % 2) * 0.12));
  lamp(w, -0.6, 0.05, 1.0, 0.95, -Math.PI / 2 * -1); lamp(w, 4.1, 0.05, 1.02, 0.95, -Math.PI / 2);
  // bin
  cyl(w, 0.19, 0.15, 0.42, mat(0x2f9e5b), -4.3, 0.27, 0.95); [[0, 0.5, 0, 0x33363b], [0.12, 0.5, 0.08, 0xffa81f], [-0.1, 0.53, 0.04, 0xe5eaf2], [0.3, 0.12, 0.1, 0x33363b]].forEach(([x, y, z, c]) => ball(w, 0.11, mat(c, { roughness: 0.3 }), -4.3 + x, y, 0.95 + z));
  // pothole
  pothole(w, -2.45, Y + 0.028, 2.45, 0.95);
  const br = brackets(th.hot, 0.82); br.position.set(-2.45, 0.18, 2.45); w.add(br);
  const p1 = pin(0xe5372b, 0.95); w.add(p1); const r1 = [ring(0xe5372b), ring(0xe5372b)]; r1.forEach((r) => { r.position.set(-2.45, 0.1, 2.45); w.add(r); });
  // society
  tower(w, 3.95, -2.15, 1.3, 3.0, 1.25, th.main, night); tower(w, 2.4, -2.35, 1.2, 3.7, 1.15, night ? 0x5b747f : 0xf7f9fc, night); tower(w, 1.05, -2.45, 0.95, 2.4, 1.0, th.tower, night);
  const wall = mat(night ? 0x6a7a80 : 0xfdf0db); box(w, 1.35, 0.42, 0.12, wall, 0.85, 0.25, 0.35, 0.03); box(w, 1.75, 0.42, 0.12, wall, 4.05, 0.25, 0.35, 0.03);
  [1.55, 3.15].forEach((x) => { box(w, 0.2, 0.95, 0.2, mat(th.deep), x, 0.5, 0.35, 0.04); ball(w, 0.1, new T.MeshStandardMaterial({ color: 0xfff3cf, emissive: 0xffd98a, emissiveIntensity: 1.6 }), x, 1.05, 0.35); });
  box(w, 1.8, 0.24, 0.1, mat(th.main), 2.35, 1.28, 0.35, 0.04); [1.62, 3.08].forEach((x) => box(w, 0.05, 0.36, 0.05, mat(th.deep), x, 1.08, 0.35, 0.01));
  box(w, 0.62, 0.72, 0.55, mat(0xffffff), 3.72, 0.4, 0.78, 0.04); box(w, 0.72, 0.09, 0.65, mat(th.hot), 3.72, 0.8, 0.78, 0.03); box(w, 0.03, 0.3, 0.36, mat(0x9ccbff, { roughness: 0.05 }), 3.4, 0.5, 0.78, 0.01);
  person(w, 3.24, 0.06, 1.02, th.deep, 0.95); person(w, 1.2, 0.06, 0.92, 0xe5653f, 0.85);
  const arm = new T.Group(); arm.position.set(3.05, 0.42, 0.72); w.add(arm); box(w, 0.14, 0.5, 0.14, mat(0x39424f), 3.05, 0.27, 0.72, 0.03);
  for (let i = 0; i < 7; i++) box(arm, 0.2, 0.055, 0.055, mat(i % 2 ? 0xffffff : 0xe5372b), -0.1 - i * 0.2, 0, 0, 0.012);
  const p2 = pin(th.main, 0.7); w.add(p2);
  // cars
  const c1 = car(th.hot), c2 = car(0xffffff); w.add(c1, c2);
  const path = new T.CatmullRomCurve3([[-5.0, 1.62], [-2, 1.62], [0.6, 1.62], [1.75, 1.55], [2.3, 1.05], [2.35, 0.3], [2.35, -0.5], [2.35, -1.0]].map(([x, z]) => new T.Vector3(x, Y + 0.03, z)), false, 'centripetal');
  // drops
  const dm = glassMat(th.glass, { deep: 0.14 });
  const drops = [[-5.4, 2.6, 0.9, 0.42], [-4.7, 3.7, -1.2, 0.24], [5.4, 3.5, 0.6, 0.34], [0.3, 4.2, -1.4, 0.3], [5.0, 1.5, 3.1, 0.24], [-1.2, 3.1, 2.2, 0.17]].map(([x, y, z, r]) => { const m = add(w, new T.SphereGeometry(r, 40, 30), dm, x, y, z, false); m.userData.y = y; return m; });
  const cam = new T.PerspectiveCamera(27, 1, 0.1, 60), look = new T.Vector3(0, 0.75, 0.1); let mode = 0, m = 0;
  return {
    scene: s, cam, setMode: (v) => { mode = v; },
    tick(t, still, asp) {
      m += (mode - m) * (still ? 1 : 0.06);
      w.rotation.y = Math.sin(t * 0.32) * 0.13 + 0.06 - m * 0.16; w.position.y = Math.sin(t * 0.7) * 0.07;
      p1.position.set(-2.45, 0.42 + Math.abs(Math.sin(t * 1.7)) * 0.32, 2.45); p1.rotation.y = 0.35 + Math.sin(t) * 0.3;
      br.scale.setScalar(1 + Math.sin(t * 2.4) * 0.06);
      r1.forEach((r, i) => { const a = (t * 0.45 + i * 0.5) % 1; r.scale.setScalar(0.3 + a * 1.15); r.material.opacity = 0.55 * (1 - a); });
      p2.position.set(2.35, 1.75 + Math.sin(t * 1.5) * 0.12, 0.35); p2.rotation.y = 0.35 + Math.sin(t * 0.9 + 1) * 0.3;
      const q = (t % 15) / 15; let u; const stop = 0.615;
      if (q < 0.42) u = stop * (1 - Math.pow(1 - q / 0.42, 1.8)); else if (q < 0.58) u = stop; else u = stop + (1 - stop) * Math.pow((q - 0.58) / 0.42, 1.25);
      u = Math.min(u, 0.999); const a = path.getPointAt(u), d = path.getTangentAt(u); c1.position.copy(a); c1.rotation.y = Math.atan2(-d.z, d.x); c1.scale.setScalar(Math.min(1, Math.min(u, 1 - u) * 18));
      const e = (v) => v * v * (3 - 2 * v), op = e(T.MathUtils.clamp((q - 0.47) / 0.1, 0, 1)) * (1 - e(T.MathUtils.clamp((q - 0.88) / 0.09, 0, 1))); arm.rotation.z = -op * 1.25;
      const v = (t * 0.07 + 0.3) % 1; c2.position.set(4.9 - v * 9.8, Y + 0.03, 2.5 - 0.0); c2.rotation.y = Math.PI; c2.scale.setScalar(0.92 * Math.min(1, Math.min(v, 1 - v) * 16)); if (c2.position.x < -1.2 && c2.position.x > -3.7) c2.position.z = 2.5 + 0.0; c2.visible = v < 0.56; if (v > 0.5) c2.scale.setScalar(0.92 * Math.max(0.001, (0.56 - v) / 0.06));
      drops.forEach((o, i) => { o.position.y = o.userData.y + Math.sin(t * 0.8 + i * 1.7) * 0.2; const b = Math.sin(t * 1.6 + i) * 0.06; o.scale.set(1 + b, 1 - b, 1 + b); });
      const z = asp < 1.05 ? 1.05 / asp : 1, zoom = (1.1 - 0.12 * Math.abs(m)) * z;
      cam.position.set((7.4 + m * 1.5) * zoom, 9.8 * zoom, 20.6 * zoom); look.set(m * 0.9, 0.95 + Math.abs(m) * 0.1, 0.1 - m * 0.2); cam.lookAt(look);
    },
  };
}
function mini(th, night, build, cy = 0.35, dist = 1, turn = -0.35) {
  const s = stage(th, night), g = new T.Group(); s.add(g); const fn = build(g); const cam = new T.PerspectiveCamera(25, 1, 0.1, 30);
  return { scene: s, cam, tick(t, still, asp, i) { g.rotation.y = turn + Math.sin(t * 0.55 + i) * 0.26; fn && fn(t); cam.position.set(2.2 * dist, 3.0 * dist + cy * 0.5, 5.6 * dist); cam.lookAt(0, cy - 0.06, 0); } };
}
const slab = (g, th, top) => { add(g, new RoundedBoxGeometry(2.5, 0.3, 1.9, 5, 0.14), glassMat(th.glass, { deep: 0.42 }), 0, -0.24, 0, false); return box(g, 2.32, 0.1, 1.72, mat(top, { roughness: 0.8, clearcoat: 0.1 }), 0, -0.05, 0, 0.04); };
const MINI = {
  pothole: (th, n) => mini(th, n, (g) => { slab(g, th, 0x4a525f); [-0.85, 0, 0.85].forEach((x) => box(g, 0.42, 0.012, 0.07, mat(0xffffff), x, 0.006, -0.52, 0.004)); pothole(g, -0.15, 0.004, 0.18, 0.95); const c = new T.Group(); c.position.set(0.88, 0, 0.35); g.add(c); box(c, 0.34, 0.04, 0.34, mat(0xff7a1a), 0, 0.02, 0, 0.01); cyl(c, 0.03, 0.13, 0.46, mat(0xff7a1a), 0, 0.26, 0); cyl(c, 0.068, 0.092, 0.1, mat(0xffffff), 0, 0.27, 0); const b = brackets(th.hot, 0.74); b.position.set(-0.15, 0.14, 0.18); g.add(b); return (t) => b.scale.setScalar(1 + Math.sin(t * 2.4) * 0.07); }, 0.1),
  garbage: (th, n) => mini(th, n, (g) => { slab(g, th, 0xe9eef6); const m = mat(0x2f9e5b); cyl(g, 0.46, 0.36, 0.85, m, 0, 0.43, 0, 40); for (let i = 0; i < 12; i++) { const a = (i / 12) * 6.283; box(g, 0.05, 0.7, 0.05, mat(0x26874d), Math.cos(a) * 0.425, 0.43, Math.sin(a) * 0.425, 0.02); } const lid = new T.Group(); lid.position.set(-0.42, 0.95, 0); g.add(lid); cyl(lid, 0.5, 0.5, 0.07, m, 0.42, 0, 0, 40); [[0, 0.92, 0.06, 0.24, 0x2c3038], [0.22, 0.95, -0.06, 0.19, th.hot], [-0.18, 0.96, -0.12, 0.2, 0xdfe5ee], [0.8, 0.17, 0.35, 0.2, 0x2c3038], [-0.8, 0.13, 0.4, 0.15, th.hot], [0.62, 0.12, -0.45, 0.14, 0xdfe5ee]].forEach(([x, y, z, r, c]) => { ball(g, r, mat(c, { roughness: 0.25 }), x, y, z); cyl(g, 0.02, 0.045, 0.09, mat(c), x, y + r, z); }); return (t) => { lid.rotation.z = 0.75 + Math.sin(t * 1.8) * 0.12; }; }, 0.42),
  water: (th, n) => mini(th, n, (g) => { slab(g, th, 0xe9eef6); const m = mat(0x7f8ea3, { metalness: 0.65, roughness: 0.28 }), w = mat(0x3aa0ff, { roughness: 0.02, clearcoat: 1, transparent: true, opacity: 0.82 }); const p = cyl(g, 0.17, 0.17, 2.0, m, 0, 0.85, -0.1); p.rotation.z = Math.PI / 2; [-0.8, 0.8].forEach((x) => { cyl(g, 0.17, 0.17, 0.85, m, x, 0.42, -0.1); const f = cyl(g, 0.25, 0.25, 0.09, m, x * 0.62, 0.85, -0.1); f.rotation.z = Math.PI / 2; ball(g, 0.19, m, x, 0.85, -0.1); }); const wh = add(g, new T.TorusGeometry(0.2, 0.04, 12, 30), mat(0xe5372b), 0, 1.22, -0.1); wh.rotation.x = Math.PI / 2; cyl(g, 0.03, 0.03, 0.3, m, 0, 1.08, -0.1); const pu = cyl(g, 0.62, 0.62, 0.02, w, 0.05, 0.012, 0.25, 48); pu.scale.z = 0.72; const d = [...Array(9)].map(() => { const o = ball(g, 0.055, w, 0, 0, 0); return o; }); return (t) => { wh.rotation.z = t * 0.9; d.forEach((o, i) => { const a = (t * 0.9 + i / 9) % 1; o.position.set(0.05 + Math.sin(i * 4) * 0.08, 0.74 - a * a * 0.72, 0.06 + a * 0.24); o.scale.set(1, 1.5 - a * 0.4, 1); }); pu.scale.x = 1 + Math.sin(t * 3) * 0.03; }; }, 0.5),
  light: (th, n) => mini(th, n, (g) => { slab(g, th, 0x4a525f); box(g, 2.32, 0.07, 0.6, mat(0xdfe5ee), 0, 0.02, -0.55, 0.02); const l = lamp(g, -0.35, 0.05, -0.45, 0.82, -0.6); tree(g, 0.75, 0.05, -0.55, 0.85); return (t) => { const k = (t * 0.6) % 1, f = k > 0.55 && k < 0.85 ? (Math.sin(t * 38) > 0 ? 0.05 : 0.8) : 1; l.bulb.emissiveIntensity = 2.6 * f; l.cone.opacity = 0.24 * f; }; }, 0.72, 1.12),
  manhole: (th, n) => mini(th, n, (g) => { slab(g, th, 0x4a525f); const h = cyl(g, 0.5, 0.5, 0.02, mat(0x0c0e12, { roughness: 1, clearcoat: 0 }), -0.2, 0.012, 0.05, 48); const r = add(g, new T.TorusGeometry(0.52, 0.06, 14, 52), mat(0x8b95a5, { metalness: 0.6, roughness: 0.3 }), -0.2, 0.03, 0.05); r.rotation.x = Math.PI / 2; const c = new T.Group(); c.position.set(0.55, 0.3, -0.05); c.rotation.z = -0.95; g.add(c); cyl(c, 0.5, 0.5, 0.08, mat(0x9aa5b6, { metalness: 0.65, roughness: 0.32 }), 0, 0, 0, 48); [0.15, 0.27, 0.39].forEach((q) => { const o = add(c, new T.TorusGeometry(q, 0.018, 8, 40), mat(0x6c7788, { metalness: 0.6 }), 0, 0.045, 0); o.rotation.x = Math.PI / 2; }); const s = new T.Group(); s.position.set(-0.85, 0, 0.55); g.add(s); [-0.17, 0.17].forEach((x) => { const o = box(s, 0.04, 0.55, 0.04, mat(0x39424f), x, 0.26, 0, 0.01); o.rotation.x = 0.12; }); box(s, 0.5, 0.2, 0.05, mat(0xffc21f), 0, 0.42, 0.04, 0.02); [-0.15, 0, 0.15].forEach((x) => { const o = box(s, 0.05, 0.2, 0.056, mat(0x22262d), x, 0.42, 0.041, 0.005); o.rotation.z = 0.5; }); const k = ring(0xe5372b); k.position.set(-0.2, 0.05, 0.05); g.add(k); return (t) => { const a = (t * 0.5) % 1; k.scale.setScalar(0.55 + a * 0.45); k.material.opacity = 0.75 * (1 - a); }; }, 0.15),
  build: (th, n) => mini(th, n, (g) => { slab(g, th, 0xe6d9c3); const c = mat(0xc9cfd9, { roughness: 0.8, clearcoat: 0 }), b = mat(0xc6603c, { roughness: 0.85, clearcoat: 0 }); [[-0.75, -0.5], [0.15, -0.5], [-0.75, 0.3], [0.15, 0.3]].forEach(([x, z]) => box(g, 0.11, 1.15, 0.11, c, x, 0.57, z, 0.01)); [0.56, 1.14].forEach((y) => box(g, 1.12, 0.08, 1.0, c, -0.3, y, -0.1, 0.02)); for (let j = 0; j < 4; j++) for (let i = 0; i < 4 - (j > 2 ? 1 : 0); i++) box(g, 0.2, 0.1, 0.1, b, -0.62 + i * 0.215 + (j % 2) * 0.07, 0.06 + j * 0.115, 0.32, 0.01); const cr = new T.Group(); cr.position.set(0.78, 0, -0.35); g.add(cr); box(cr, 0.12, 1.75, 0.12, mat(0xffb020), 0, 0.88, 0, 0.02); const j = new T.Group(); j.position.y = 1.72; cr.add(j); box(j, 1.35, 0.09, 0.09, mat(0xffb020), -0.36, 0, 0, 0.02); box(j, 0.2, 0.2, 0.2, mat(0x59606b), 0.26, -0.04, 0, 0.03); const r = cyl(j, 0.008, 0.008, 0.5, mat(0x22262d), -0.85, -0.28, 0), l = box(j, 0.22, 0.12, 0.16, b, -0.85, -0.56, 0, 0.02); const s = new T.Group(); s.position.set(0.72, 0.42, 0.62); g.add(s); const d = cyl(s, 0.22, 0.22, 0.05, mat(0xe5372b), 0, 0, 0, 40); d.rotation.x = Math.PI / 2; box(s, 0.28, 0.07, 0.06, mat(0xffffff), 0, 0, 0.012, 0.01); box(s, 0.04, 0.4, 0.04, mat(0x59606b), 0, -0.27, -0.02, 0.01); return (t) => { j.rotation.y = Math.sin(t * 0.7) * 0.55; const y = Math.sin(t * 0.9) * 0.12; l.position.y = -0.56 + y; r.scale.y = 1 - y * 2; r.position.y = -0.28 + y / 2; }; }, 0.62, 1.1),
  photo: (th, n) => mini(th, n, (g) => { const p = new T.Group(); p.position.y = 0.6; p.rotation.x = -0.12; g.add(p); box(p, 0.95, 1.7, 0.13, mat(0x1b2433, { roughness: 0.15, clearcoat: 1 }), 0, 0, 0, 0.12); box(p, 0.84, 1.56, 0.02, mat(0xbfd9ff, { roughness: 0.1 }), 0, 0, 0.065, 0.01); box(p, 0.84, 0.62, 0.022, mat(0x4a525f), 0, -0.3, 0.066, 0.01); const h = pothole(p, 0, -0.32, 0.08, 0.42); h.rotation.x = Math.PI / 2; const b = brackets(th.hot, 0.33); b.position.set(0, -0.32, 0.11); b.rotation.x = Math.PI / 2; p.add(b); const s = cyl(p, 0.09, 0.09, 0.03, mat(0xffffff), 0, -0.68, 0.085); s.rotation.x = Math.PI / 2; const fl = new T.PointLight(0xffffff, 0, 5); fl.position.set(0.3, 0.6, 0.8); g.add(fl); ball(g, 0.17, glassMat(th.glass), 0.85, 1.25, 0.1); return (t) => { b.scale.setScalar(1 + Math.sin(t * 2.6) * 0.08); fl.intensity = t % 3.2 < 0.14 ? 26 : 0; s.scale.setScalar(t % 3.2 < 0.2 ? 0.8 : 1); }; }, 0.6, 1.0, 0.3),
  place: (th, n) => mini(th, n, (g) => { slab(g, th, 0xdfe9f8); box(g, 2.32, 0.02, 0.2, mat(0xffffff), 0, 0.005, 0.2, 0.005); box(g, 0.2, 0.02, 1.72, mat(0xffffff), 0.3, 0.006, 0, 0.005); [[-0.6, -0.42, 0.5], [0.85, -0.42, 0.35], [-0.6, 0.65, 0.25], [0.85, 0.62, 0.42]].forEach(([x, z, h], i) => box(g, 0.55, h, 0.36, mat(i % 2 ? th.tower : 0xffffff), x, h / 2, z, 0.05)); const p = pin(0xe5372b, 1.05), r = [ring(0xe5372b), ring(0xe5372b)]; g.add(p, ...r); r.forEach((o) => o.position.set(0.3, 0.03, 0.2)); return (t) => { const a = Math.abs(Math.sin(t * 1.9)); p.position.set(0.3, 0.05 + a * 0.4, 0.2); p.rotation.y = 0.75 + Math.sin(t) * 0.3; r.forEach((o, i) => { const k = (t * 0.6 + i * 0.5) % 1; o.scale.setScalar(0.1 + k * 0.75); o.material.opacity = 0.6 * (1 - k); }); }; }, 0.42),
  track: (th, n) => mini(th, n, (g) => { const c = new T.Group(); c.position.y = 0.62; g.add(c); box(c, 1.25, 1.6, 0.1, mat(th.main), 0, 0, 0, 0.09); box(c, 1.08, 1.4, 0.03, mat(0xffffff), 0, -0.02, 0.055, 0.04); box(c, 0.5, 0.14, 0.12, mat(0x9aa5b6, { metalness: 0.6 }), 0, 0.78, 0.03, 0.04); const o = [0.42, 0.08, -0.26].map((y) => { box(c, 0.5, 0.07, 0.02, mat(0xc6d0de), 0.16, y, 0.075, 0.02); const d = cyl(c, 0.1, 0.1, 0.05, mat(0x20a05a), -0.32, y, 0.08); d.rotation.x = Math.PI / 2; return d; }); const k = new T.Group(); k.position.set(0.55, -0.55, 0.2); c.add(k); const d = cyl(k, 0.36, 0.36, 0.13, mat(0x20a05a, { roughness: 0.15, clearcoat: 1 }), 0, 0, 0, 48); d.rotation.x = Math.PI / 2; const a = box(k, 0.09, 0.2, 0.06, mat(0xffffff), -0.12, -0.03, 0.08, 0.02), b = box(k, 0.09, 0.36, 0.06, mat(0xffffff), 0.05, 0.02, 0.08, 0.02); a.rotation.z = 0.8; b.rotation.z = -0.7; return (t) => { const q = (t * 0.45) % 1; o.forEach((e, i) => { const v = T.MathUtils.clamp((q - i * 0.18) * 9, 0, 1); e.scale.setScalar(0.35 + 0.65 * v); }); const v = T.MathUtils.clamp((q - 0.55) * 8, 0, 1); k.scale.setScalar(0.82 + 0.18 * v + Math.sin(v * Math.PI) * 0.16); }; }, 0.55, 1.0, 0.28),
  map: (th, n) => { const s = stage(th, n, { big: true }), g = new T.Group(); s.add(g); add(g, new RoundedBoxGeometry(7.4, 0.5, 5.4, 6, 0.24), glassMat(th.glass, { deep: 0.42 }), 0, -0.34, 0, false); box(g, 7.0, 0.12, 5.0, mat(n ? 0x2b3c44 : 0xe3ebf7, { roughness: 0.8 }), 0, -0.04, 0, 0.05); const r = mat(n ? 0x51666f : 0xffffff, { roughness: 0.6 }); [-1.55, 0.1, 1.65].forEach((z) => box(g, 7, 0.02, 0.2, r, 0, 0.03, z, 0.005)); [-2.35, -0.55, 1.25, 2.75].forEach((x) => box(g, 0.2, 0.02, 5, r, x, 0.031, 0, 0.005)); const cs = [0xffffff, th.tower, 0xffe2b8, 0xf2f5fa, th.main]; let k = 0; [-3.0, -1.75, -1.1, 0.05, 0.7, 2.0, 3.15].forEach((x) => [-2.1, -1.0, -0.4, 0.7, 1.15, 2.1].forEach((z) => { k++; if (k % 5 === 2) { tree(g, x, 0.03, z, 0.55); return; } if (k % 7 === 5) { box(g, 0.45, 0.04, 0.4, mat(0x8fd3a0), x, 0.04, z, 0.02); return; } const h = 0.18 + ((k * 37) % 10) * 0.07; box(g, 0.42, h, 0.36, mat(cs[k % 5]), x, h / 2 + 0.02, z, 0.04); })); const p = [[-1.95, -1.3], [1.95, -1.42], [2.35, 1.35], [-1.55, 1.75]], sh = new T.Shape(); p.forEach(([x, z], i) => (i ? sh.lineTo(x, -z) : sh.moveTo(x, -z))); const a = add(g, new T.ExtrudeGeometry(sh, { depth: 0.95, bevelEnabled: false }), softGlass(th.main, 0.2), 0, 0.04, 0, false); a.rotation.x = -Math.PI / 2; a.receiveShadow = false; const em = new T.MeshStandardMaterial({ color: th.main, emissive: th.main, emissiveIntensity: 0.35 }); [0.05, 0.99].forEach((y) => p.forEach(([x, z], i) => { const [u, v] = p[(i + 1) % 4], L = Math.hypot(u - x, v - z), o = box(g, L, 0.045, 0.045, em, (x + u) / 2, y, (z + v) / 2, 0.01); o.rotation.y = -Math.atan2(v - z, u - x); })); const q = pin(0xe5372b, 1.25), rs = [0, 1, 2].map(() => ring(0xe5372b)); g.add(q, ...rs); const cam = new T.PerspectiveCamera(27, 1, 0.1, 40); return { scene: s, cam, tick(t, still, asp) { g.rotation.y = Math.sin(t * 0.4) * 0.16 - 0.12; g.position.y = Math.sin(t * 0.8) * 0.05; const c = (t % 7) / 7, e = c < 0.35 ? 1 : c < 0.5 ? 1 - (c - 0.35) / 0.15 : c < 0.85 ? 0 : (c - 0.85) / 0.15, f = e * e * (3 - 2 * e), x = 0.1 + f * 0.75, z = 0.1 + f * 0.5, l = Math.sin(Math.min(1, Math.max(0, e > 0 && e < 1 ? e : 0)) * Math.PI); q.position.set(x, 1.05 + l * 0.6 + Math.sin(t * 2) * 0.05, z); q.rotation.y = 0.45 + Math.sin(t) * 0.25; rs.forEach((o, i) => { const k = (t * 0.42 + i / 3) % 1; o.position.set(x, 1.02, z); o.scale.setScalar(0.15 + k * 0.95); o.material.opacity = 0.6 * (1 - k); }); const m = asp < 1.2 ? 1.2 / asp : 1; cam.position.set(3.4 * m, 8.6 * m, 11.6 * m); cam.lookAt(0, 0.45, 0.1); } }; },
};
// flowing liquid behind the page (cheap: drawn small and stretched)
function liquid(pal, dark) {
  const m = new T.ShaderMaterial({ depthTest: false, uniforms: { t: { value: 0 }, r: { value: new T.Vector2(1, 1) }, a: { value: new T.Vector3(...pal[0]) }, b: { value: new T.Vector3(...pal[1]) }, c: { value: new T.Vector3(...pal[2]) }, k: { value: dark ? 1 : 0 } }, vertexShader: 'varying vec2 v;void main(){v=uv;gl_Position=vec4(position.xy,0.,1.);}', fragmentShader: `precision highp float;precision highp int;varying vec2 v;uniform float t,k;uniform vec2 r;uniform vec3 a,b,c;
float h(vec2 p){uvec2 q=uvec2(ivec2(p+.5+4096.));uint n=q.x*374761393u+q.y*668265263u;n=(n^(n>>13u))*1274126177u;n^=n>>16u;return float(n&65535u)/65535.;}
float n(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+vec2(1,1)),f.x),f.y);}
float f(vec2 p){return n(p)*.58+n(p*2.1+7.)*.28+n(p*4.2+3.)*.14;}
void main(){vec2 p=vec2(v.x*r.x/r.y,v.y)*r.y/420.;
if(k<.5){vec2 q=p*.8+1.1*vec2(f(p*.55+t*.05),f(p*.55+9.-t*.045));float x=f(q+t*.04);float e=.03;
vec2 g=vec2(f(q+vec2(e,0.)+t*.04)-x,f(q+vec2(0.,e)+t*.04)-x)/e;float s=clamp(.5-g.x*.55+g.y*.8,0.,1.);
vec3 o=mix(a,b,clamp(smoothstep(.25,.8,x)*.72+(1.-v.y)*.42,0.,1.));o+=(c-o)*pow(s,3.)*.55*smoothstep(0.,.5,x);o-=(1.-s)*(1.-s)*.10*(1.-o*.6);gl_FragColor=vec4(o,1.);}
else{vec2 u=p*2.4;vec2 q=u+.65*vec2(f(u*1.3+t*.07),f(u*1.3+9.-t*.06));float x=1.-abs(2.*f(q*1.9+t*.05)-1.),y=1.-abs(2.*f(q*2.3-t*.045+4.)-1.);
float l=pow(clamp(x*y,0.,1.),7.)*(r.x>700.?mix(1.,.32,smoothstep(.3,.42,v.x)):mix(1.,.28,smoothstep(.7,.55,v.y)));gl_FragColor=vec4(mix(b,a,v.y)+c*l*.6,1.);}}` });
  const s = new T.Scene(); s.add(new T.Mesh(new T.PlaneGeometry(2, 2), m)); const cam = new T.Camera();
  return { scene: s, cam, flat: true, tick(t, st, asp, i, w, h) { m.uniforms.t.value = t; m.uniforms.r.value.set(w, h); } };
}

export function mount(root, opt = {}) {
  const th = THEMES[opt.theme] || THEMES.blue, night = opt.theme === 'night';
  const els = [...root.querySelectorAll('canvas[data-view]')]; if (!els.length) return null;
  let gl; try { gl = new T.WebGLRenderer({ antialias: true, alpha: true, powerPreference: 'high-performance' }); } catch (e) { return null; }
  gl.shadowMap.enabled = true; gl.shadowMap.type = T.PCFSoftShadowMap; gl.toneMapping = T.ACESFilmicToneMapping; gl.toneMappingExposure = night ? 1.05 : 0.92; gl.setClearColor(0, 0); gl.autoClear = true; gl.setScissorTest(true);
  const pm = new T.PMREMGenerator(gl), env = pm.fromScene(new RoomEnvironment(), 0.04).texture;
  const still = window.matchMedia('(prefers-reduced-motion: reduce)'); let q = 1, dead = false, frozen = !!opt.still, raf = 0, last = 0, bad = 0, slow = 0, cnt = 0, fr = 0, bw = 0, bh = 0;
  const vs = els.map((el, i) => ({ el, i, name: el.dataset.view, x: el.getContext('2d'), on: false, w: 0, h: 0 }));
  const make = (v) => { const n = v.name; v.s = n === 'liquid' ? liquid(th.liquid, false) : n === 'abyss' ? liquid(th.abyss, true) : n === 'city' ? city(th, night) : MINI[n](th, night); if (!v.s.flat) { v.s.scene.environment = env; v.s.scene.environmentIntensity = night ? 0.35 : 0.42; } if (v.s.setMode) v.s.setMode(opt.mode || 0); };
  const size = (v) => { const w = v.el.clientWidth, h = v.el.clientHeight, d = Math.min(window.devicePixelRatio || 1, 2), k = (v.name === 'liquid' || v.name === 'abyss' ? 0.5 : v.name === 'city' ? Math.min(d, 1.5) : Math.min(d, 1.75)) * q; v.w = w; v.h = h; const a = Math.max(1, Math.round(w * k)), b = Math.max(1, Math.round(h * k)); if (v.el.width !== a || v.el.height !== b) { v.el.width = a; v.el.height = b; } };
  const draw = (v, t) => {
    if (!v.s) make(v); size(v); const w = v.el.width, h = v.el.height; if (w < 2 || h < 2) return;
    if (w > bw || h > bh) { bw = Math.max(bw, w); bh = Math.max(bh, h); gl.setSize(bw, bh, false); }
    gl.toneMapping = v.s.flat ? T.NoToneMapping : T.ACESFilmicToneMapping;
    gl.setViewport(0, 0, w, h); gl.setScissor(0, 0, w, h); if (v.s.cam.isPerspectiveCamera) { v.s.cam.aspect = w / h; v.s.cam.updateProjectionMatrix(); }
    v.s.tick(t, still.matches || frozen, w / h, v.i, v.w, v.h); gl.render(v.s.scene, v.s.cam);
    v.x.clearRect(0, 0, w, h); v.x.drawImage(gl.domElement, 0, bh - h, w, h, 0, 0, w, h);
  };
  const T0 = 7.5; let base = 0;
  const loop = (t) => {
    raf = 0; if (dead || still.matches || frozen) { last = 0; return; }
    fr++; if (fr % 2) {
      const act = vs.filter((v) => v.on); if (!act.length) { last = 0; return; }
      if (last) { const g = t - last; cnt++; if (g > 75) slow++; bad = g > 320 ? bad + 1 : 0; if (bad > 2) { freeze(); return; } if (cnt >= 12) { if (slow > 7) { if (q > 0.6) q = q === 1 ? 0.75 : 0.55; else { freeze(); return; } } cnt = slow = 0; } }
      last = t; const s = T0 + (t - base) / 1000; act.forEach((v, i) => { if (v.name === 'city' || v.s === undefined || act.length < 4 || (fr >> 1) % 2 === i % 2) draw(v, s); });
    }
    raf = requestAnimationFrame(loop);
  };
  const freeze = () => { frozen = true; q = 1; vs.forEach((v) => { if (v.on) draw(v, T0); }); };
  const go = () => { if (dead) return; if (still.matches || frozen) vs.forEach((v) => { if (v.on) draw(v, T0); }); else if (!raf) { if (!base) base = performance.now(); raf = requestAnimationFrame(loop); } };
  const io = new IntersectionObserver((r) => { r.forEach((e) => { const v = vs.find((o) => o.el === e.target); v.on = e.isIntersecting; }); go(); }, { rootMargin: '120px' }); els.forEach((e) => io.observe(e));
  const ro = new ResizeObserver(() => go()); ro.observe(root); still.addEventListener('change', go);
  return { setMode(m) { opt.mode = m; vs.forEach((v) => v.s && v.s.setMode && v.s.setMode(m)); go(); }, wake() { if (opt.still) { opt.still = false; frozen = false; go(); } }, destroy() { dead = true; cancelAnimationFrame(raf); io.disconnect(); ro.disconnect(); still.removeEventListener('change', go); gl.dispose(); gl.forceContextLoss(); } };
}

// The mascot's life. World units: the mascot is about 1.3 wide. Everything it does is in DEEDS near the end.
import * as THREE from 'three';
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js';

const $ = id => document.getElementById(id), APP = document.body.dataset.app !== undefined,   // in the app: MascotScreen.java tells it what happens
  rnd = (a = 1, b) => b === undefined ? Math.random() * a : a + Math.random() * (b - a);
const pick = a => a[Math.floor(Math.random() * a.length)], clamp = (v, a, b) => Math.max(a, Math.min(b, v)), ease = x => x * x * (3 - 2 * x);
const C = { body: 0xf0714a, side: 0xd95c37, ink: 0x231815, lid: 0x34323b, white: 0xffffff, sun: 0xffc53d, sky: 0x4fb3e8, leaf: 0x5aa469, rose: 0xe8557a };

// ------------------------------------------------------------ room
const gl = new THREE.WebGLRenderer({ antialias: true });
gl.setPixelRatio(Math.min(devicePixelRatio, 2));
gl.shadowMap.enabled = true;
gl.shadowMap.type = THREE.PCFSoftShadowMap;
document.body.prepend(gl.domElement);
const scene = new THREE.Scene(), cam = new THREE.PerspectiveCamera(32, 1, 0.1, 80);
const sky = new THREE.HemisphereLight(0xffffff, 0xf8f6f3, 2.4), sun = new THREE.DirectionalLight(0xfff6ea, 1.15), lamp = new THREE.PointLight(0xffb070, 0, 14, 1.4);
sun.castShadow = true;
sun.shadow.mapSize.set(1024, 1024);
sun.shadow.radius = 7;
sun.shadow.bias = -0.0006;
sun.shadow.normalBias = 0.03;
Object.assign(sun.shadow.camera, { left: -7, right: 7, top: 9, bottom: -3, near: 1, far: 30 });
scene.add(sky, sun, sun.target, lamp);
const mat = (color, o) => new THREE.MeshStandardMaterial({ color, roughness: .75, ...o });
function mesh(geo, color, x = 0, y = 0, z = 0, parent = scene, o) {
  const m = new THREE.Mesh(geo, color.isMaterial ? color : mat(color, o));
  m.position.set(x, y, z);
  m.castShadow = m.receiveShadow = true;
  parent.add(m);
  return m;
}
const box = (w, h, d, r = .06) => new RoundedBoxGeometry(w, h, d, 4, Math.min(r, w / 2.01, h / 2.01, d / 2.01)), ball = r => new THREE.SphereGeometry(r, 28, 20), tube = (a, b, h) => new THREE.CylinderGeometry(a, b, h, 32);
const room = { w: 6, h: 8, back: -4, front: 3.2 };
const wall = () => mat(0xffffff, { roughness: 1 }), plane = new THREE.PlaneGeometry(1, 1);
const floor = mesh(plane, wall()), back = mesh(plane, wall()), left = mesh(plane, wall()), right = mesh(plane, wall()), top_ = mesh(plane, wall());
for (const m of [floor, back, left, right, top_]) m.castShadow = false;
floor.rotation.x = -Math.PI / 2; left.rotation.y = Math.PI / 2; right.rotation.y = -Math.PI / 2; top_.rotation.x = Math.PI / 2;
const paper = document.createElement('canvas'), pen = paper.getContext('2d'), art = new THREE.CanvasTexture(paper);   // what it painted on the back wall
art.colorSpace = THREE.SRGBColorSpace;
paper.width = paper.height = 1024;
const picture = mesh(plane, new THREE.MeshStandardMaterial({ map: art, transparent: true, roughness: 1 }));
picture.castShadow = false;

function resize() {
  const w = innerWidth, h = innerHeight, tall = w < h;
  gl.setSize(w, h, false);
  cam.aspect = w / h;
  room.w = tall ? 4.9 : clamp(6.4 * w / h, 7, 13);
  room.h = tall ? clamp(4.7 * h / w, 6, 11) : 6;
  cam.userData.y = tall ? room.h * .5 : 2.7;
  cam.userData.look = tall ? room.h * .385 : 2.1;
  const half = Math.tan(cam.fov / 2 * Math.PI / 180);
  cam.userData.z = room.front - .9 + (tall ? room.w / 2 / (half * cam.aspect) : 2.75 / half) * .97;
  if (APP && tall) cam.userData.look -= .3;
  cam.updateProjectionMatrix();
  const end = cam.userData.z + 1, mid = (room.back + end) / 2, deep = end - room.back;
  floor.scale.set(room.w, deep, 1); floor.position.set(0, 0, mid);
  top_.scale.set(room.w, deep, 1); top_.position.set(0, room.h, mid);
  back.scale.set(room.w, room.h, 1); back.position.set(0, room.h / 2, room.back);
  left.scale.set(deep, room.h, 1); left.position.set(-room.w / 2, room.h / 2, mid);
  right.scale.set(deep, room.h, 1); right.position.set(room.w / 2, room.h / 2, mid);
  picture.scale.set(3.6, 3.6, 1); picture.position.set(0, 2.1, room.back + .01);
  sun.position.set(-4, 11, 8);
  lamp.position.set(room.w / 2 - .9, 2.6, -2.4);
  things?.place();
}

// ------------------------------------------------------------ the mascot
const me = new THREE.Group(), body = new THREE.Group();
scene.add(me); me.add(body);
const skin = mat(C.body), under = mat(C.side), ink = mat(C.ink, { roughness: .35 });
const trunk = mesh(box(1.3, 1.12, .92, .13), skin, 0, .84, 0, body);
const legs = [-.36, -.12, .12, .36].map((x, i) => { const g = new THREE.Group(); g.position.set(x, .32, i % 2 ? .18 : -.12); mesh(box(.17, .34, .2, .05), under, 0, -.15, 0, g); body.add(g); return g; });
const arms = [-1, 1].map(s => { const g = new THREE.Group(); g.position.set(s * .63, .82, .04); mesh(box(.36, .26, .3, .08), skin, s * .16, 0, 0, g); body.add(g); return g; });
const eyes = [-.29, .29].map(x => { const g = new THREE.Group(); g.position.set(x, 1.0, .465); mesh(box(.115, .29, .05, .055), ink, 0, 0, 0, g).castShadow = false; mesh(ball(.022), mat(0xffffff, { emissive: 0xffffff, emissiveIntensity: .7 }), .025, .08, .028, g).castShadow = false; body.add(g); return g; });
const mouth = mesh(box(.15, .1, .05, .045), ink, 0, .76, .465, body);
mouth.castShadow = false;
const hand = new THREE.Group(); hand.position.set(.42, .02, .12); arms[1].add(hand);

// every day it wears something else
const WEAR = [
  g => { for (const x of [-.13, .13]) mesh(ball(.12), C.sky, x, .6, .5, g).scale.set(1.1, .8, .45); mesh(ball(.055), 0xffffff, 0, .6, .53, g); },
  g => { mesh(box(1.38, .17, 1, .08), C.leaf, 0, .56, 0, g); mesh(box(.2, .42, .1, .05), C.leaf, .34, .4, .53, g); },
  g => { for (const x of [-.29, .29]) mesh(new THREE.TorusGeometry(.2, .025, 10, 36), C.ink, x, 1, .5, g); mesh(box(.2, .03, .03, .01), C.ink, 0, 1.02, .5, g); },
  g => { for (let i = 0; i < 6; i++) mesh(ball(.075), C.rose, -.45 + Math.sin(i * 1.047) * .1, 1.44 + Math.cos(i * 1.047) * .1, .3, g); mesh(ball(.07), C.sun, -.45, 1.44, .35, g); },
  g => { const b = mesh(new THREE.TorusGeometry(.69, .045, 12, 40, Math.PI), C.lid, 0, 1, 0, g); b.scale.y = .72; for (const x of [-.69, .69]) mesh(tube(.2, .2, .12), C.sky, x, 1, 0, g).rotation.z = Math.PI / 2; },
  g => { mesh(tube(.24, .24, .13), C.sun, .25, 1.45, 0, g); for (let i = 0; i < 6; i++) mesh(new THREE.ConeGeometry(.075, .16, 12), C.sun, .25 + Math.sin(i * 1.047) * .18, 1.58, Math.cos(i * 1.047) * .18, g); },
];
const FRESH = [[0x4fb3e8, 0xf7d9c8], [0xffc53d, 0xcfe6f5], [0xe8557a, 0xd9edd9], [0x5aa469, 0xfbe3b5], [0x8b6fd1, 0xf5d3dc], [0xff8a4c, 0xd8d3f0], [0x2fb5a6, 0xf3e2c8]];   // ball and rug
const wear = new THREE.Group(); body.add(wear);
function dress(day = Math.floor((Date.now() - new Date().getTimezoneOffset() * 6e4) / 864e5)) { if (wear.day !== day) { wear.day = day; wear.clear(); WEAR[day % WEAR.length](wear); const [b, r] = FRESH[day % FRESH.length]; things.ball.material.color.set(b); things.rug.material.color.set(r); } return day; }

// what the body aims for; the frame loop eases towards it, so every move flows into the next
const rest = () => ({ lean: 0, tilt: 0, squash: 0, y: 0, aL: 0, aR: 0, fL: 0, fR: 0, ex: 0, ey: 0, lid: 0, mouth: .0, turn: null, roll: 0, flip: 0 });
let pose = rest(), now = rest();
const st = { x: 0, z: 0, face: 0, walking: 0, step: 0, up: 0, pokedUntil: 0, blink: 2, size: 1, night: false, call: false };

// ------------------------------------------------------------ things in the room
const things = (() => {
  const t = {};
  t.ball = mesh(ball(.27), C.sky); mesh(new THREE.TorusGeometry(.27, .022, 10, 40), 0xffffff, 0, 0, 0, t.ball); t.ball.v = new THREE.Vector3();
  t.desk = new THREE.Group(); mesh(box(1.5, .09, .8, .04), 0xf3e2c8, 0, .62, 0, t.desk);
  for (const x of [-.64, .64]) for (const z of [-.3, .3]) mesh(tube(.035, .03, .6), 0xe3cda9, x, .3, z, t.desk);
  t.laptop = new THREE.Group(); t.laptop.position.set(.12, .67, .02); mesh(box(.62, .03, .42, .015), C.lid, 0, .015, 0, t.laptop);
  const lid = mesh(box(.62, .42, .025, .015), C.lid, 0, .23, .25, t.laptop); lid.rotation.x = .28; mesh(ball(.035), 0xffffff, 0, .01, .014, lid).scale.z = .3; t.desk.add(t.laptop);
  t.mug = new THREE.Group(); mesh(tube(.1, .09, .2), 0xffffff, 0, .1, 0, t.mug); mesh(tube(.085, .085, .01), 0x5b3a29, 0, .2, 0, t.mug); mesh(new THREE.TorusGeometry(.055, .018, 8, 20), 0xffffff, .12, .1, 0, t.mug);
  t.mugHome = () => { t.desk.add(t.mug); t.mug.position.set(-.5, .665, .12); t.mug.rotation.set(0, 0, 0); }; t.mugHome();
  t.plant = new THREE.Group(); mesh(tube(.24, .18, .36), 0xf5f0ea, 0, .18, 0, t.plant);
  t.leaves = [...Array(9)].map((_, i) => { const l = mesh(ball(.13), C.leaf, 0, 0, 0, t.plant), a = i * 2.4; l.scale.set(.55, 2.3, .3); l.position.set(Math.cos(a) * .17, .72 + i % 3 * .1, Math.sin(a) * .17); l.rotation.set(Math.sin(a) * .55, 0, -Math.cos(a) * .55); return l; });
  t.lamp = new THREE.Group(); mesh(tube(.2, .22, .05), 0xe3cda9, 0, .03, 0, t.lamp); mesh(tube(.02, .02, 2), 0xe3cda9, 0, 1, 0, t.lamp);
  t.shade = mesh(tube(.2, .32, .36), mat(0xfff3e0, { emissive: 0xffb070, emissiveIntensity: 0 }), 0, 2.05, 0, t.lamp);
  t.rug = mesh(tube(1.05, 1.05, .025), 0xf7d9c8, 0, .0125, 0); t.rug.castShadow = false;
  scene.add(t.desk, t.plant, t.lamp);
  // a window and a clock that follow the real time of day
  t.window = new THREE.Group(); t.view = mesh(plane, new THREE.MeshBasicMaterial({ color: 0x9fd6f5 }), 0, 0, .012, t.window); t.view.scale.set(1.9, 2.1, 1);
  t.orb = mesh(new THREE.CircleGeometry(.2, 32), new THREE.MeshBasicMaterial({ color: 0xffe08a }), .5, .55, .016, t.window);
  t.stars = [[-.6, .7], [-.2, .3], [.1, .8], [-.7, -.1], [.7, .1], [.3, -.3], [-.35, -.55], [.75, .85]].map(([x, y]) => mesh(new THREE.CircleGeometry(.018, 10), new THREE.MeshBasicMaterial({ color: 0xffffff }), x, y, .015, t.window));
  t.puffs = [0, 1].map(i => { const g = new THREE.Group(); for (const [x, y, r] of [[-.16, 0, .1], [0, .05, .15], [.17, 0, .11]]) mesh(new THREE.CircleGeometry(r, 24), new THREE.MeshBasicMaterial({ color: 0xffffff }), x, y, .02, g); g.position.y = i ? -.35 : .25; t.window.add(g); return g; });
  mesh(new THREE.CircleGeometry(.9, 40, 0, Math.PI), new THREE.MeshBasicMaterial({ color: 0x8cc79a }), 0, -1.04, .022, t.window).scale.y = .42; t.hill = t.window.children.at(-1);
  for (const [w, h, x, y] of [[.12, 2.32, -1, 0], [.12, 2.32, 1, 0], [2.12, .12, 0, 1.1], [2.3, .14, 0, -1.12], [.06, 2.1, 0, 0], [1.9, .06, 0, 0]]) mesh(box(w, h, .16, .03), 0xffffff, x, y, .06, t.window);
  t.clock = new THREE.Group(); const face = mesh(tube(.42, .42, .08), 0xffffff, 0, 0, 0, t.clock); face.rotation.x = Math.PI / 2; mesh(new THREE.TorusGeometry(.42, .045, 12, 48), C.body, 0, 0, .03, t.clock);
  for (let i = 0; i < 12; i++) mesh(box(.02, i % 3 ? .04 : .08, .01, .004), 0xb7a893, Math.sin(i * .5236) * .33, Math.cos(i * .5236) * .33, .045, t.clock).rotation.z = -i * .5236;
  t.hands = [[.045, .2], [.03, .29]].map(([w, h]) => { const g = new THREE.Group(); mesh(box(w, h, .015, .007), C.ink, 0, h / 2 - .02, .055, g); t.clock.add(g); return g; });
  scene.add(t.window, t.clock);
  t.time = () => {
    const h = clock(), sun = daylight(), dark = sun < .25, low = !dark && sun < 1;
    t.hands[0].rotation.z = -h * Math.PI / 6; t.hands[1].rotation.z = -(h % 1) * 2 * Math.PI;
    t.view.material.color.set(dark ? 0x1d2547 : low ? 0xffc79a : 0x9fd6f5); t.orb.material.color.set(dark ? 0xf4f0dc : low ? 0xff9a5c : 0xffe08a); t.hill.material.color.set(dark ? 0x26383f : 0x8cc79a);
    t.stars.forEach(s => s.visible = dark); t.puffs.forEach((p, i) => { p.visible = !dark; p.position.x = ((T * (.03 + i * .02) + i) % 1.3) - .65; });
  };
  t.place = () => {
    const w = room.w / 2;
    t.desk.position.set(-w + 1.05, 0, -2.6); t.plant.position.set(w - .55, 0, -3.3); t.lamp.position.set(w - .9, 0, -2.6);
    t.rug.position.set(w * .28, .0125, -.6);
    const tall = innerWidth < innerHeight; t.window.position.set(tall ? .55 : w * .56, tall ? room.h * .62 : 3.75, room.back); t.clock.position.set(tall ? -1.45 : -w * .56, tall ? room.h * .62 + .4 : 4, room.back + .05);
  };
  t.ball.position.set(1.4, .27, .8);
  return t;
})();

const bits = [];   // short-lived: confetti, letters, bubbles
function bit(geo, color, p, v, life, o = {}) {
  const m = mesh(geo, color, p.x, p.y, p.z, scene, { transparent: true, ...o.mat });
  m.castShadow = !!o.shadow;
  bits.push({ m, v: new THREE.Vector3(...v), life, age: 0, g: o.g ?? 0, spin: o.spin ?? 0, grow: o.grow ?? 0, sway: o.sway ?? 0, x: p.x });
  return m;
}
function glyph(s, color) {
  const c = document.createElement('canvas'); c.width = c.height = 128;
  const g = c.getContext('2d'); g.font = '700 96px Figtree,system-ui,sans-serif'; g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillStyle = color; g.fillText(s, 64, 68);
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; return t;
}
const glyphs = {};
function letter(s, color, size = .42) {
  const t = glyphs[s + color] ??= glyph(s, color), p = head();
  const m = new THREE.Sprite(new THREE.SpriteMaterial({ map: t, transparent: true }));
  m.position.set(p.x + rnd(.2, .5), p.y + .1, p.z + .3); m.scale.setScalar(size); scene.add(m);
  bits.push({ m, v: new THREE.Vector3(.12, .55, 0), life: 2.4, age: 0, g: 0, spin: 0, grow: .12, sway: .12, x: m.position.x });
}
const head = () => new THREE.Vector3(st.x, st.up + 1.45 * st.size, st.z);
function confetti(p, n = 40, f = 3) { for (let i = 0; i < n; i++) bit(plane, pick([C.sun, C.sky, C.rose, C.leaf, C.body]), p, [rnd(-f, f), rnd(1, f * 1.7), rnd(-f, f) * .6], rnd(1.6, 3), { g: 5, spin: rnd(-9, 9), mat: { side: 2 } }).scale.set(.09, .13, 1); }

// ------------------------------------------------------------ time, and doing one thing after another
let T = 0, turnNo = 0;
/** Hours since midnight. ?at=21.5 in the address shows another time. */
const AT = parseFloat(new URLSearchParams(location.search).get('at'));
const clock = () => { const n = new Date(); return isNaN(AT) ? n.getHours() + n.getMinutes() / 60 : AT; };
/** 1 by day, 0 when it is dark outside, in between at dawn and dusk. Longer days in summer, as in the middle of the northern half of the world. */
function daylight() {
  const n = new Date(), day = (n - new Date(n.getFullYear(), 0, 1)) / 864e5, tilt = .409 * Math.sin((day - 80) / 365 * 2 * Math.PI), half = Math.acos(-Math.tan(.56) * Math.tan(tilt)) * 12 / Math.PI;
  return clamp((half - Math.abs(clock() - 12.5)) / .7 + .5, 0, 1);
}
const asleep = () => (clock() >= 23 || clock() < 7) && T >= st.pokedUntil;   // a tap wakes it for a few minutes
const jobs = new Set();
class Stop extends Error {}
/** Tools for one deed. As soon as the mascot turns to something else, every wait in the old deed ends it. */
function doer(no) {
  const over = () => no !== turnNo;
  const go = (len, each) => new Promise((ok, no_) => jobs.add({ t: 0, len, each, ok, no: no_, over }));
  const d = {
    go, wait: s => go(s), ease: (s, f) => go(s, x => f(ease(x))),
    /** f(seconds since start) until it returns true. */
    until: (f, max = 12) => new Promise((ok, no_) => jobs.add({ t: 0, len: max, until: f, ok, no: no_, over })),
    set: o => Object.assign(pose, o),
    face: async (x, z, s = .35) => { st.goal = Math.atan2(x - st.x, z - st.z); await d.wait(s); },
    you: async (s = .35) => { st.goal = 0; await d.wait(s); },
    async walk(x, z, speed = 1.5) {
      x = clamp(x, -room.w / 2 + .8, room.w / 2 - .8); z = clamp(z, -3.1, 2.1);
      for (const p of around(st.x, st.z, x, z)) {
        await d.until(() => {
          const dx = p[0] - st.x, dz = p[1] - st.z, l = Math.hypot(dx, dz);
          if (l < .07) return true;
          st.goal = Math.atan2(dx, dz); st.walking = speed;
          const s = Math.min(l, speed * dt * clamp(1.6 - Math.abs(turn(st.face, st.goal)), .1, 1));
          st.x += dx / l * s; st.z += dz / l * s;
        }, 14);
      }
      st.walking = 0;
    },
    async hop(h = .6, s = .5) {
      d.set({ squash: .22 }); await d.wait(.13); d.set({ squash: -.14 });
      await go(s, x => st.up = floorY + 4 * h * x * (1 - x)); st.up = floorY; d.set({ squash: .2 }); await d.wait(.1); d.set({ squash: 0 });
    },
    async say(words, s = 1.4) { await d.until(t => { pose.mouth = .4 + .6 * Math.abs(Math.sin(t * 11)); return t > s; }, s + 1); pose.mouth = 0; },
    thing: (make, home) => { const o = make(); mine.push(() => home ? home(o) : o.removeFromParent()); return o; },
  };
  return d;
}
let mine = [], floorY = 0, dt = .016;
const turn = (a, b) => Math.atan2(Math.sin(b - a), Math.cos(b - a));
/** The way there, going round the desk. */
function around(x0, z0, x1, z1) {
  const k = things.desk.position, edge = k.x + 1.45, near = k.z + 1.15, inside = (x, z) => x < edge && z < near;
  if (inside(x0, z0) === inside(x1, z1)) return [[x1, z1]];
  return [[edge + .05, near + .05], [x1, z1]];
}

// ------------------------------------------------------------ painting
const DOODLES = {
  'a sun': g => { g.arc(0, 0, 60, 0, 7); for (let i = 0; i < 10; i++) { const a = i * .628; g.moveTo(Math.cos(a) * 85, Math.sin(a) * 85); g.lineTo(Math.cos(a) * 125, Math.sin(a) * 125); } },
  'a heart': g => { g.moveTo(0, 90); g.bezierCurveTo(-150, -10, -70, -120, 0, -45); g.bezierCurveTo(70, -120, 150, -10, 0, 90); },
  'a snail': g => { for (let a = 0; a < 18; a += .2) g.lineTo(Math.cos(a) * a * 5, Math.sin(a) * a * 5 - 10); g.moveTo(-90, 90); g.lineTo(130, 90); g.quadraticCurveTo(150, 40, 130, 10); },
  'itself': g => { g.rect(-90, -70, 180, 130); g.moveTo(-40, -30); g.lineTo(-40, 5); g.moveTo(40, -30); g.lineTo(40, 5); for (const x of [-60, -20, 20, 60]) { g.moveTo(x, 60); g.lineTo(x, 95); } },
  'a house': g => { g.rect(-80, -20, 160, 120); g.moveTo(-105, -20); g.lineTo(0, -110); g.lineTo(105, -20); g.rect(-20, 40, 40, 60); },
  'a cat': g => { g.arc(0, 0, 75, 0, 7); g.moveTo(-65, -40); g.lineTo(-60, -110); g.lineTo(-20, -72); g.moveTo(65, -40); g.lineTo(60, -110); g.lineTo(20, -72); for (const s of [-1, 1]) for (const y of [10, 28]) { g.moveTo(s * 40, y); g.lineTo(s * 120, y + (y - 19)); } },
  'a rocket': g => { g.moveTo(-40, 70); g.lineTo(-40, -30); g.quadraticCurveTo(0, -140, 40, -30); g.lineTo(40, 70); g.closePath(); g.moveTo(-40, 30); g.lineTo(-85, 90); g.lineTo(-40, 70); g.moveTo(40, 30); g.lineTo(85, 90); g.lineTo(40, 70); },
};
const spots = [[220, 300], [512, 240], [800, 310], [250, 640], [780, 650], [512, 560]];
let painted = 0;

// ------------------------------------------------------------ everything it can do
// [name, what it says at the top, how much it likes it now, the deed]. mood: energy 0..1, bored 0..1. hour: 0..23
const mood = { energy: .8, bored: .5 };
const W = () => room.w / 2 - .9;
const DEEDS = [
  ['stroll', () => pick(['Walking up and down', 'Going nowhere in particular', 'Just pacing']), () => 1, async d => {
    for (let i = 0; i < rnd(2, 4); i++) { await d.walk(rnd(-W(), W()), rnd(-1.6, 1.4), rnd(1, 1.8)); d.set({ ex: rnd(-1, 1), ey: rnd(-.5, 1) }); await d.wait(rnd(.4, 1.3)); }
  }],
  ['bored', () => pick(['So bored', 'Is anything going to happen?', 'Counting the walls. Still five']), () => 1.2 * mood.bored, async d => {
    await d.walk(rnd(-1, 1), rnd(.2, 1.4)); await d.you(); d.set({ squash: .16, lid: .5, aL: .3, aR: .3 });
    for (let i = 0; i < 3; i++) { d.set({ ex: 1, tilt: .08 }); await d.wait(1); d.set({ ex: -1, tilt: -.08 }); await d.wait(1); }
    d.set({ squash: -.08, lid: .8, ey: 1 }); await d.wait(.6); d.set({ squash: .26, mouth: .5 }); await d.wait(1.1);
  }],
  ['glass', () => pick(['Is somebody out there?', 'Hello? I can see you', 'Checking on you']), () => .9, async d => {
    await d.walk(rnd(-.4, .4), 2.1, 1.2); await d.you(); d.set({ lean: .12, ey: .3 }); await d.wait(.8);
    for (let i = 0; i < 2; i++) { d.set({ ex: -1, tilt: .16 }); await d.wait(.8); d.set({ ex: 1, tilt: -.16 }); await d.wait(.8); }
    d.set({ ex: 0, tilt: 0, fR: 1.5 }); for (let i = 0; i < 3; i++) { d.set({ fR: 1.7 }); await d.wait(.12); d.set({ fR: 1.1 }); await d.wait(.16); }
    d.set({ fR: 0, aR: 2.3 }); for (let i = 0; i < 4; i++) { d.set({ aR: 2.6 }); await d.wait(.17); d.set({ aR: 2 }); await d.wait(.17); }
  }],
  ['ball', () => pick(['Playing football against itself', 'Kick. Miss. Kick again', 'World cup final']), () => 1.2 * mood.energy, async d => {
    const b = things.ball;
    for (let i = 0; i < rnd(3, 6); i++) {
      await d.until(() => { const p = b.position, dx = p.x - st.x, dz = p.z - st.z, l = Math.hypot(dx, dz); st.goal = Math.atan2(dx, dz); if (l < .85) { st.walking = 0; return true; } st.walking = 2.4; st.x = clamp(st.x + dx / l * 2.4 * dt, -W(), W()); st.z = clamp(st.z + dz / l * 2.4 * dt, -2, 2); }, 6);
      st.walking = 0; d.set({ lean: -.2 }); await d.wait(.14); d.set({ lean: .22 });
      const a = st.goal + rnd(-.5, .5); b.v.set(Math.sin(a) * rnd(3, 6), rnd(1, 4.5), Math.cos(a) * rnd(3, 5)); await d.wait(.2); d.set({ lean: 0 }); await d.wait(rnd(.3, .9));
    }
    if (rnd() < .5) { await d.you(); d.set({ aL: 2.6, aR: 2.6 }); await d.hop(.7); await d.hop(.5); }
  }],
  ['juggle', () => 'Balancing the ball. Do not breathe', () => .5, async d => {
    const b = things.ball; await d.walk(b.position.x, b.position.z, 2); b.held = true; mine.push(() => { b.held = false; }); await d.you();
    d.set({ aL: 1.4, aR: 1.4, ey: 1 });
    await d.until(t => { const s = Math.sin(t * 2.6) * Math.min(1, t / 3); b.position.set(st.x + s * .22, 1.42 + .27 + Math.abs(Math.sin(t * 5)) * .05, st.z); b.rotation.z = -s; pose.tilt = -s * .16; st.x = clamp(st.x + s * .4 * dt, -W(), W()); return t > 5; });
    b.held = false; b.v.set(rnd(-2, 2), 1, 1.5); d.set({ aL: .2, aR: .2, ey: -.6 }); await d.wait(1);
  }],
  ['coffee', () => pick(['Coffee first', 'Third cup today', 'One more sip']), h => h > 5 && h < 12 ? 1.8 : .5, async d => {
    const k = things.desk.position; await d.walk(k.x - .5 > -W() ? k.x - .5 : k.x + .1, k.z + 1.2); await d.face(k.x - .4, k.z);
    d.set({ fR: 1.4 }); await d.wait(.4); hand.add(things.mug); things.mug.position.set(.06, -.1, .1); mine.push(things.mugHome);
    await d.walk(rnd(-.8, .8), rnd(.2, 1.2), 1); await d.you();
    for (let i = 0; i < 3; i++) { d.set({ fR: 1.5, aR: .2 }); await d.wait(.9); bit(ball(.05), 0xffffff, head().add(new THREE.Vector3(.7, -.3, .4)), [0, .4, 0], 1.6, { grow: 1.4, sway: .1, mat: { opacity: .5 } }); d.set({ fR: 2.2, aR: -.5, lid: .9, lean: -.12 }); await d.wait(.9); d.set({ lid: 0, lean: 0, fR: 1.3 }); }
    d.set({ squash: -.1 }); await d.wait(.3); mood.energy = 1; await d.walk(k.x + .6, k.z + 1.2, 2.6);
  }],
  ['nap', () => pick(['Asleep. Do not tell anyone', 'Five more minutes', 'Dreaming about buttons']), h => (h > 22 || h < 6 ? 4 : .25) + 1.5 * (1 - mood.energy), async d => {
    const r = things.rug.position; await d.walk(r.x, r.z, .9); await d.you(); d.set({ mouth: 1, lid: .6, aL: 2.4, aR: 2.4, squash: -.12 }); await d.wait(1.1);
    d.set({ mouth: 0, lid: 1, aL: 0, aR: 0, squash: .24 }); const n = asleep() ? 40 : 6;
    for (let i = 0; i < n; i++) { letter(i % 3 ? 'z' : 'Z', st.night ? '#e8e2da' : '#b7a893', .3 + i % 3 * .08); d.set({ squash: .2 }); await d.wait(1.2); d.set({ squash: .28 }); await d.wait(1.2); if (rnd() < .12) { d.set({ tilt: rnd(-.12, .12) }); } }
    mood.energy = Math.min(1, mood.energy + .5); if (rnd() < .4) { d.set({ lid: 0, squash: -.15 }); await d.hop(.35, .3); d.set({ ex: 1 }); await d.wait(.4); d.set({ ex: -1 }); await d.wait(.5); }
  }],
  ['paint', () => 'Painting on the wall again', () => .9, async d => {
    const name = pick(Object.keys(DOODLES)), [sx, sy] = spots[painted++ % spots.length], color = pick(['#f0714a', '#4fb3e8', '#5aa469', '#e8557a', '#ffb52e']);
    if (painted > spots.length) { say('Cleaning the wall to start over'); pen.clearRect(0, 0, 1024, 1024); art.needsUpdate = true; painted = 1; }
    await d.walk(clamp((sx / 1024 - .5) * 3.6, -W(), W()), -3.1); await d.face(st.x, -9);
    const brush = d.thing(() => { const g = new THREE.Group(); mesh(tube(.025, .025, .5), 0xe3cda9, 0, .2, 0, g); mesh(ball(.055), new THREE.Color(color).getHex(), 0, .48, 0, g); hand.add(g); return g; }, o => o.removeFromParent());
    const s = rnd(.9, 1.25), r = rnd(-.15, .15); pen.lineWidth = 13; pen.lineCap = pen.lineJoin = 'round'; pen.strokeStyle = color;
    await d.until(t => {
      const x = Math.min(1, t / 4.5), L = 1500; pose.aR = 2 + .4 * Math.sin(t * 9); pose.fR = 1 + .4 * Math.cos(t * 7);
      const w = 340 * s; pen.clearRect(sx - w / 2, sy - w / 2, w, w); pen.save(); pen.translate(sx, sy); pen.rotate(r); pen.scale(s, s); pen.setLineDash([x * L, L]); pen.beginPath(); DOODLES[name](pen); pen.stroke(); pen.restore(); art.needsUpdate = true; return x >= 1;
    });
    d.set({ aR: 0, fR: 0 }); await d.you(); say('It painted ' + name); d.set({ aL: 1.5, aR: 1.5 }); await d.hop(.4); await d.wait(1.4);
  }],
  ['dance', () => pick(['There is music. You cannot hear it', 'Dance break', 'This is its song']), () => mood.energy, async d => {
    await d.walk(rnd(-.7, .7), rnd(0, 1)); await d.you(); const b = rnd(2, 2.8);
    await d.until(t => { const k = t * b * Math.PI, q = Math.floor(t * b / 8) % 3; pose.tilt = .2 * Math.sin(k); pose.squash = .12 * Math.abs(Math.sin(k)); pose.aL = q ? 1.4 + Math.sin(k * 2) : 2.5; pose.aR = q ? 1.4 - Math.sin(k * 2) : 2.5; if (q === 2) st.goal += 5 * dt; else st.goal = .5 * Math.sin(k / 2); if (Math.random() < dt * 1.6) letter(pick(['♪', '♫']), pick(['#d9532f', '#4fb3e8', '#e8557a'])); return t > 8; });
    st.goal = 0; d.set(rest()); await d.wait(.3);
  }],
  ['moonwalk', () => 'Moonwalking, badly', () => .4, async d => {
    const s = pick([-1, 1]); await d.walk(s * W(), rnd(0, 1)); st.goal = s * Math.PI / 2; await d.wait(.4); d.set({ lean: .12 });
    await d.until(() => { st.x -= s * 1.1 * dt; st.walking = .9; return s * st.x < -W() + .2; }); st.walking = 0; d.set({ lean: 0, aR: 2.4 }); await d.you(); await d.wait(.9);
  }],
  ['trip', () => 'Nobody saw that', () => .5, async d => {
    await d.walk(rnd(-1, 1), rnd(-.5, 1), 2.4); d.set({ lean: 1.35, aL: 1.7, aR: 1.7, y: .44 }); await d.wait(.35); st.shake = .25; await d.wait(1.3);
    d.set({ lean: 0, y: 0, aL: 0, aR: 0 }); await d.wait(.5); await d.you(); d.set({ ex: 1 }); await d.wait(.6); d.set({ ex: -1 }); await d.wait(.6); d.set({ ex: 0, squash: .1 }); await d.wait(.7);
  }],
  ['balloon', () => 'This was a bad idea', () => .45, async d => {
    await d.walk(rnd(-.8, .8), rnd(-.4, .6)); await d.you(); const c = pick([C.rose, C.sky, C.sun]);
    const b = d.thing(() => { const g = new THREE.Group(), m = mesh(ball(.42), c, 0, 1.15, 0, g, { roughness: .25 }); m.scale.y = 1.18; mesh(tube(.008, .008, .75), 0xb7a893, 0, .36, 0, g); scene.add(g); return g; });
    mine.push(() => { st.up = floorY; }); const x0 = st.x, high = room.h - 3.4; d.set({ aR: 2.75, ey: 1 });
    await d.until(t => { st.up = high * ease(Math.min(1, t / 6)) + (t > 6 ? .12 * Math.sin(t * 2) : 0); st.x = x0 + .5 * Math.sin(t * .9) * Math.min(1, t / 3); pose.tilt = .1 * Math.sin(t * 1.3); b.position.set(st.x + .66, st.up + 1.35, st.z + .05); b.rotation.z = -.1 * Math.sin(t * 1.3); if (t > 3) pose.ey = -1; st.walking = t > 4 ? 1.2 : 0; return t > 9; });
    st.walking = 0; confetti(b.position.clone().add(new THREE.Vector3(0, 1.1, 0)), 16, 2); b.visible = false; d.set({ aL: 2.6, aR: 2.6, ey: 0, mouth: 1 }); await d.wait(.35);
    let v = 0; await d.until(() => { v += 13 * dt; st.up = Math.max(0, st.up - v * dt); return st.up <= 0; }); st.shake = .4; d.set({ ...rest(), squash: .5 }); await d.wait(.5); d.set({ squash: 0 }); await d.wait(1);
  }],
  ['cube', () => 'A box! It moved. No it did not', () => .5, async d => {
    const x = rnd(-.9, .9), z = .3, b = d.thing(() => { const g = new THREE.Group(); for (const [w, h, dd, px, py, pz] of [[1.7, 1.55, .06, 0, .78, .8], [1.7, 1.55, .06, 0, .78, -.8], [.06, 1.55, 1.6, -.82, .78, 0], [.06, 1.55, 1.6, .82, .78, 0], [1.7, .06, 1.66, 0, 1.55, 0]]) mesh(box(w, h, dd, .02), 0xdcb27c, px, py, pz, g); mesh(box(.3, .06, 1.68, .01), 0xf5e3c4, 0, 1.56, 0, g); scene.add(g); return g; });
    b.position.set(x, room.h, z); await d.walk(x + (x > 0 ? -1.7 : 1.7), z); let v = 0; d.set({ ey: 1 }); await d.until(() => { v += 14 * dt; b.position.y = Math.max(0, b.position.y - v * dt); return b.position.y <= 0; }); st.shake = .3; letter('!', '#d9532f'); await d.hop(.5); d.set({ ey: 0 }); await d.face(x, z); await d.wait(.9);
    me.visible = false; mine.push(() => { me.visible = true; }); confetti(new THREE.Vector3(st.x, .8, st.z), 8, 1); await d.wait(1.6); say('Definitely just a box');
    await d.until(t => { b.position.x = x + Math.sin(t * .9) * W() * .7; b.position.y = Math.abs(Math.sin(t * 8)) * .09; b.rotation.y = .12 * Math.sin(t * 4); b.position.x = clamp(b.position.x, -W() + .1, W() - .1); return t > 7; });
    st.x = b.position.x; st.z = z; b.visible = false; me.visible = true; confetti(new THREE.Vector3(st.x, 1, z), 34); await d.you(.05); d.set({ aL: 2.6, aR: 2.6 }); await d.hop(.8); await d.wait(.6);
  }],
  ['blocks', () => pick(['Building a tower', 'Architect at work']), () => .6, async d => {
    const x = rnd(-.5, .5), z = .1, s = [], n = 4 + Math.floor(rnd(3)); mine.push(() => s.forEach(b => scene.remove(b)));
    for (let i = 0; i < n; i++) { const a = i % 2 ? 1 : -1; await d.walk(x + a * 1.35, z + .3, 2.4); await d.face(x, z, .2); d.set({ fL: 1.5, fR: 1.5, aL: i * .22, aR: i * .22 }); await d.wait(.3); const b = mesh(box(.42, .36, .42, .05), [C.sky, C.sun, C.rose, C.leaf][i % 4], x + rnd(-.07, .07), 0, z); b.rotation.y = rnd(-.3, .3); s.push(b); await d.ease(.3, k => b.position.y = .18 + i * .36 + (1 - k) * .9); d.set(rest()); }
    await d.you(); d.set({ aL: 2.6, aR: 2.6 }); await d.hop(.4); await d.wait(.5); d.set(rest()); await d.wait(.8); await d.face(x, z); say('Oops'); d.set({ lean: .3, fL: 1.6, fR: 1.6 }); const v = s.map((_, i) => [Math.sin(st.goal) * rnd(1, 2.4), rnd(0, 2), rnd(-1, 1.6)]);
    await d.until(t => { s.forEach((b, i) => { v[i][1] -= 9 * dt; b.position.x = clamp(b.position.x + v[i][0] * dt, -W() - .5, W() + .5); b.position.z += v[i][2] * dt; b.position.y += v[i][1] * dt; if (b.position.y < .18) { b.position.y = .18; v[i][1] *= -.35; v[i][0] *= .8; v[i][2] *= .8; } else b.rotation.x += v[i][2] * dt * 2; }); return t > 1.8; }); d.set(rest()); await d.you(); await d.wait(1);
  }],
  ['butterfly', () => 'Chasing a butterfly', h => h > 6 && h < 20 ? .6 : .1, async d => {
    const b = d.thing(() => { const g = new THREE.Group(); g.w = [-1, 1].map(s => { const p = new THREE.Group(), m = mesh(new THREE.CircleGeometry(.13, 20), pick([C.sky, C.rose, C.sun]), s * .11, 0, 0, p, { side: 2 }); m.scale.y = 1.4; g.add(p); return p; }); scene.add(g); return g; });
    await d.until(t => { b.position.set(Math.sin(t * .8) * W(), 1.75 + .35 * Math.sin(t * 2.3) + (t > 9 ? (t - 9) * 2 : 0), .4 + .9 * Math.cos(t * .63)); b.w.forEach((w, i) => w.rotation.y = (i ? 1 : -1) * (.3 + Math.sin(t * 22) * .8)); const dx = b.position.x - st.x, dz = b.position.z - st.z, l = Math.hypot(dx, dz); st.goal = Math.atan2(dx, dz); pose.ey = 1; if (l > .7 && t < 9) { st.walking = 2; st.x += dx / l * 1.7 * dt; st.z += dz / l * 1.7 * dt; pose.aL = pose.aR = 2.3; } else { st.walking = 0; st.up = t < 9 ? Math.abs(Math.sin(t * 7)) * .3 : 0; } return t > 11.5; });
    st.up = 0; st.walking = 0; d.set({ ...rest(), ey: 1 }); await d.you(); d.set({ aR: 2.4 }); await d.wait(1.2);
  }],
  ['ceiling', () => 'Gravity is optional today', () => .3, async d => {
    await d.walk(rnd(-.5, .5), -.2); await d.you(); d.set({ squash: .3 }); await d.wait(.5); d.set({ squash: -.1 }); const h = room.h - .02; mine.push(() => { floorY = 0; st.up = 0; pose.flip = now.flip = 0; });
    await d.ease(1.3, k => { st.up = h * k; pose.flip = now.flip = Math.PI * k; }); floorY = st.up = h; st.shake = .2; await d.wait(.5);
    for (let i = 0; i < 3; i++) await d.walk(rnd(-W(), W()), rnd(-1, 1), 1.6); await d.you(); d.set({ aR: 2.5 }); await d.wait(1.2); d.set({ aR: 0, ey: 1 }); await d.wait(.5); letter('?', '#d9532f'); await d.wait(.6); floorY = 0;
    await d.go(.9, x => { st.up = h * (1 - x * x); pose.flip = now.flip = Math.PI * (1 + x); }); st.shake = .4; pose.flip = now.flip = 0; st.up = 0; d.set({ squash: .5 }); await d.wait(.4); d.set({ squash: 0 }); await d.wait(.8);
  }],
  ['tiny', () => 'Tiny ones. Where do they come from?', () => .3, async d => {
    const n = 5, dir = pick([-1, 1]), g = d.thing(() => { const g = new THREE.Group(); for (let i = 0; i < n; i++) { const c = body.clone(); c.position.set(0, 0, 0); c.rotation.set(0, dir * Math.PI / 2, 0); c.scale.setScalar(.28); g.add(c); } scene.add(g); return g; });
    await d.walk(rnd(-.4, .4), -.8); await d.you(.1);
    await d.until(t => { g.children.forEach((c, i) => { c.position.set(dir * (-room.w / 2 - .5 - i * .6 + t * 1.15), Math.abs(Math.sin(t * 9 + i)) * .1, 1); c.rotation.z = Math.sin(t * 9 + i) * .1; }); const x = g.children[2].position.x; pose.ex = clamp(x - st.x, -1, 1); pose.ey = -1; st.goal = clamp(x * .3, -.7, .7); return t > (room.w + 4) / 1.15; }, 20);
    await d.you(); d.set({ ex: 0, ey: 0 }); letter('?', '#d9532f'); await d.wait(1.5);
  }],
  ['cloud', () => 'It is raining, but only here', () => .35, async d => {
    const g = d.thing(() => { const g = new THREE.Group(); for (const [x, y, r] of [[-.4, 0, .3], [0, .12, .42], [.42, 0, .32], [.1, -.08, .3]]) mesh(ball(r), 0xdfe6ee, x, y, 0, g); scene.add(g); return g; }); g.position.set(-room.w, 3, 0); const drop = tube(.012, .012, .13), end = 10; let wx = rnd(-W(), W());
    await d.until(t => { g.position.x += (st.x - g.position.x) * dt * 1.5; g.position.z += (st.z - g.position.z) * dt * 1.5; g.position.y = 2.9 + (t > end - 1 ? (t - end + 1) * 4 : 0); if (t > 1.5 && t < end - 1) { for (let i = 0; i < 2; i++) if (rnd() < .7) bit(drop, C.sky, g.position.clone().add(new THREE.Vector3(rnd(-.6, .6), -.2, rnd(-.3, .3))), [0, -4, 0], .62); pose.lid = .4; const dx = wx - st.x; if (Math.abs(dx) < .15) wx = -Math.sign(st.x || 1) * rnd(.5, W()); st.goal = Math.sign(dx) * 1.3; st.walking = 2; st.x += Math.sign(dx) * 1.5 * dt; } else st.walking = 0; return t > end; }, 14);
    st.walking = 0; await d.you(); d.set({ lid: 0 }); await d.until(t => { pose.tilt = .25 * Math.sin(t * 38); return t > .9; }); for (let i = 0; i < 12; i++) bit(ball(.03), C.sky, head(), [rnd(-2, 2), rnd(0, 2), rnd(-1, 2)], .8, { g: 7 }); d.set({ tilt: 0 }); await d.wait(1);
  }],
  ['magic', () => 'And now, a disappearance', () => .35, async d => {
    await d.walk(rnd(-1, 1), .6); await d.you(); d.set({ aL: 1.5, aR: 1.5 }); await d.wait(.8); d.set({ aL: 2.7, aR: 2.7 }); await d.ease(.7, k => { st.size = 1 - k; st.goal += .5; }); mine.push(() => { st.size = 1; }); confetti(new THREE.Vector3(st.x, .8, st.z), 26); await d.wait(1.8);
    st.x = rnd(-W(), W()); st.z = rnd(-2, 1.6); st.goal = st.face = 0; confetti(new THREE.Vector3(st.x, .8, st.z), 26); await d.ease(.4, k => st.size = k); await d.hop(.6); await d.wait(.6);
  }],
  ['giant', () => 'Feeling big today', () => .2, async d => {
    await d.walk(0, -1.6); await d.you(); mine.push(() => { st.size = 1; }); for (const s of [1.35, 1.8, 2.3]) { const a = st.size; d.set({ squash: .15 }); await d.ease(.35, k => st.size = a + (s - a) * k); d.set({ squash: -.05 }); st.shake = .15; await d.wait(.4); }
    d.set({ aL: 2.4, aR: 2.4 }); await d.wait(1.4); d.set({ aL: 0, aR: 0, mouth: .8 }); await d.until(t => { st.size = Math.max(.5, 2.3 - t * 1.4); pose.tilt = .3 * Math.sin(t * 20); return t > 1.3; }); d.set(rest()); await d.wait(1.2); await d.ease(.4, k => st.size = .5 + .5 * k); await d.wait(.5);
  }],
  ['gym', () => pick(['Push-ups. That was one', 'Leg day. It has four']), () => .5 * mood.energy, async d => {
    await d.walk(rnd(-.8, .8), rnd(0, 1)); if (rnd() < .5) { st.goal = Math.PI / 2; await d.wait(.4); d.set({ lean: 1.3, y: .46, fL: 1.5, fR: 1.5 }); await d.wait(.5); for (let i = 0; i < 4; i++) { d.set({ y: .62, lean: 1.12 }); await d.wait(.5 + i * .16); d.set({ y: .43, lean: 1.42 }); await d.wait(.4); } await d.wait(.9); }
    else { await d.you(); for (let i = 0; i < 7; i++) { d.set(i % 2 ? { aL: 2.7, aR: 2.7 } : { aL: 0, aR: 0 }); await d.hop(.3, .26); } }
    d.set(rest()); mood.energy -= .25; await d.wait(.6);
  }],
  ['plant', () => pick(['Talking to the plant', 'The plant said nothing back']), () => .6, async d => {
    const p = things.plant.position; await d.walk(p.x - 1.05, p.z + .75); await d.face(p.x, p.z); await d.say('', 1.6); d.set({ tilt: .15 }); await d.wait(1); await d.until(t => { things.plant.rotation.z = .1 * Math.sin(t * 13) * (1 - t); return t > 1; }); letter('!', '#5aa469'); await d.hop(.35); await d.wait(.4);
  }],
  ['sneeze', () => 'Ah... ah...', () => .35, async d => {
    await d.you(); for (let i = 1; i < 4; i++) { d.set({ lean: -.09 * i, lid: .3 * i, mouth: .3 * i }); await d.wait(.45); d.set({ mouth: .1 }); await d.wait(.15); } d.set({ lean: .4, lid: 1, mouth: 1, squash: .2 }); say('Choo'); for (let i = 0; i < 14; i++) bit(ball(.025), 0xffffff, head().add(new THREE.Vector3(-.3, -.6, .6)), [rnd(-1, 1), rnd(-.5, 1), rnd(2, 4)], .6, { g: 4 }); st.shake = .15; const z = st.z; await d.ease(.3, k => st.z = Math.max(-3, z - .6 * k)); d.set(rest()); await d.wait(1);
  }],
  ['cake', () => 'It is somebody\'s birthday somewhere', () => .15, async d => {
    const x = rnd(-.5, .5), g = d.thing(() => { const g = new THREE.Group(); mesh(tube(.42, .42, .3), 0xf7c6cf, 0, .15, 0, g); mesh(tube(.28, .28, .24), 0xffffff, 0, .42, 0, g); g.f = [-.12, 0, .12].map(a => { mesh(tube(.018, .018, .18), C.sky, a, .63, 0, g); const f = mesh(ball(.035), mat(C.sun, { emissive: 0xff9d2e, emissiveIntensity: 1.4 }), a, .76, 0, g); f.scale.y = 1.7; return f; }); scene.add(g); return g; }); g.position.set(x, 0, 1.1);
    confetti(new THREE.Vector3(x, .6, 1.1), 14); await d.walk(x, -.1, 2); await d.you(); d.set({ aL: 2, aR: 2 }); await d.hop(.4); d.set({ aL: 0, aR: 0, lean: -.1 }); await d.wait(.8); d.set({ lean: .3, mouth: .9 }); await d.wait(.4); g.f.forEach(f => f.visible = false); for (const _ of g.f) bit(ball(.05), 0xbbb5ae, new THREE.Vector3(x + rnd(-.1, .1), .8, 1.1), [0, .5, 0], 1.4, { grow: 1.2 }); d.set(rest()); confetti(new THREE.Vector3(x, 1.4, .6), 40); await d.hop(.6); await d.wait(1.5);
  }],
];

// ------------------------------------------------------------ while Claude is working for you
const helmet = d => d.thing(() => { const g = new THREE.Group(), m = mesh(new THREE.SphereGeometry(.5, 28, 14, 0, 7, 0, Math.PI / 2), C.sun, 0, 0, 0, g); m.scale.set(1.05, .75, .85); mesh(tube(.62, .62, .05), C.sun, 0, .02, .08, g).scale.z = .85; mesh(box(.12, .08, .34, .04), 0xffffff, 0, .36, 0, g); g.position.y = 1.4; body.add(g); return g; });
const tool = (d, make) => d.thing(() => { const g = make(new THREE.Group()); hand.add(g); return g; });
const hammer = g => { mesh(tube(.03, .03, .55), 0xe3cda9, 0, .22, 0, g); mesh(box(.32, .15, .15, .03), C.lid, 0, .5, 0, g); return g; };
// what it can build: [name, pieces (geometry, colour, x, y, z), what the finished thing does]
const BUILDS = [
  ['a rocket', g => [[tube(.3, .3, .3), 0xffffff, 0, .4, 0], [box(.5, .34, .06), C.rose, -.38, .28, 0], [box(.5, .34, .06), C.rose, .38, .28, 0], [tube(.3, .3, .35), 0xffffff, 0, .73, 0], [ball(.12), C.sky, 0, .8, .24], [tube(.28, .3, .25), 0xffffff, 0, 1.03, 0], [new THREE.ConeGeometry(.29, .5, 32), C.rose, 0, 1.4, 0]], async (d, g) => {
    say('Three. Two. One.'); await d.wait(1.2); let v = 0; await d.until(t => { v += 3 * dt; g.position.y += v * dt; g.position.x += Math.sin(t * 40) * .008; pose.ey = 1; for (let i = 0; i < 2; i++) bit(ball(.08), pick([C.sun, 0xffffff, 0xffa24d]), g.position.clone().add(new THREE.Vector3(rnd(-.1, .1), .2, 0)), [rnd(-1, 1), rnd(-2, -.5), rnd(-1, 1)], .8, { grow: 1.5 }); return g.position.y > room.h + 1; }); }],
  ['a tiny robot', g => [[box(.18, .3, .22), C.lid, -.15, .15, 0], [box(.18, .3, .22), C.lid, .15, .15, 0], [box(.62, .5, .42), C.sky, 0, .55, 0], [box(.14, .36, .16), 0xffffff, -.4, .56, 0], [box(.14, .36, .16), 0xffffff, .4, .56, 0], [box(.5, .4, .4), 0xffffff, 0, 1.03, 0], [box(.09, .13, .04), C.ink, -.11, 1.05, .2], [box(.09, .13, .04), C.ink, .11, 1.05, .2], [tube(.015, .015, .2), C.lid, 0, 1.32, 0], [ball(.06), C.rose, 0, 1.44, 0]], async (d, g) => {
    say('It is alive!'); await d.until(t => { g.position.y = Math.abs(Math.sin(t * 7)) * .18; g.rotation.z = .12 * Math.sin(t * 7); pose.squash = .1 * Math.abs(Math.sin(t * 7)); pose.aL = pose.aR = 2 + .5 * Math.sin(t * 14); if (Math.random() < dt * 2) letter(pick(['♪', '♫']), '#4fb3e8'); return t > 4.5; }); }],
  ['a little home', g => [[box(1.1, .12, .8), 0xe3cda9, 0, .06, 0], [box(.95, .62, .66), 0xfff3e0, 0, .42, 0], [box(.24, .4, .05), C.body, -.2, .32, .34], [box(.24, .22, .05), C.sky, .22, .48, .34], [box(.14, .35, .14), C.rose, .3, 1.12, -.1], [new THREE.ConeGeometry(.82, .5, 4).rotateY(Math.PI / 4), C.rose, 0, .98, 0]], async (d, g) => {
    say('Home, sweet home'); for (let i = 0; i < 5; i++) { bit(ball(.07), 0xffffff, g.position.clone().add(new THREE.Vector3(.3, 1.35, -.1)), [.1, .5, 0], 2, { grow: .8, sway: .3 }); await d.wait(.45); } letter('♥', '#e8557a', .55); await d.wait(1.4); }],
  ['a flower that grows', g => [[tube(.26, .2, .32), C.body, 0, .16, 0], [tube(.22, .22, .02), 0x5b3a29, 0, .33, 0], [tube(.03, .03, .75), C.leaf, 0, .7, 0], [ball(.13), C.leaf, .15, .62, 0], ...[0, 1, 2, 3, 4, 5].map(i => [ball(.16), C.rose, Math.sin(i * 1.047) * .22, 1.2 + Math.cos(i * 1.047) * .22, 0]), [ball(.15), C.sun, 0, 1.2, .08]], async (d, g) => {
    say('For you'); await d.ease(1.2, k => g.scale.setScalar(1 + .45 * k)); await d.until(t => { g.rotation.z = .08 * Math.sin(t * 3); if (Math.random() < dt * 1.5) letter('♥', '#e8557a'); return t > 2.5; }); }],
];
const WORK = [
  ['build', () => 'Building something for you', async d => {
    const [name, parts, ending] = BUILDS[built++ % BUILDS.length], x = rnd(-.3, .3), z = .5, g = d.thing(() => { const g = new THREE.Group(); scene.add(g); return g; }); g.position.set(x, 0, z); helmet(d); tool(d, hammer);
    const list = parts(g); let side = 1; await d.walk(x + 1.25, z + .1, 2.4); await d.face(x, z);
    for (const [i, [geo, color, px, py, pz]] of list.entries()) {
      if (i && i % 4 === 0) { side = -side; await d.walk(x + .1, z - 1.05, 2.8); await d.walk(x + side * 1.25, z + .1, 2.8); await d.face(x, z, .2); }
      const m = mesh(geo, color, px, py + 1.6, pz, g); await d.ease(.22, k => { m.position.y = py + 1.6 * (1 - k); m.rotation.y = 3 * (1 - k); });
      for (let n = 0; n < 2; n++) { d.set({ aR: 1.2, fR: 2.2, lean: -.06 }); await d.wait(.11); d.set({ aR: 0, fR: .9, lean: .14 }); await d.wait(.1); for (let q = 0; q < 3; q++) bit(ball(.022), C.sun, new THREE.Vector3(x + side * .4, .6, z + .3), [rnd(-1.5, 1.5), rnd(1, 2.5), rnd(0, 1.5)], .5, { g: 8 }); }
    }
    d.set(rest()); say('It built ' + name); await d.walk(x + side * 1.35, z - .1); await d.you(); d.set({ aL: 1.6, aR: 1.6 }); await d.wait(.5); await ending(d, g); d.set(rest()); await d.wait(.5);
  }],
  ['type', () => pick(['Writing the code', 'Typing very fast', 'Almost got it']), async d => {
    const k = things.desk.position; await d.walk(k.x + .12, k.z - .72, 2.6); await d.you(); d.set({ lean: .1, ey: -.8 });
    for (let r = 0; r < 3; r++) { await d.until(t => { pose.fL = 1 + .35 * Math.sin(t * 26); pose.fR = 1 + .35 * Math.cos(t * 23); if (Math.random() < dt * 5) { const c = pick(['{ }', '</>', '01', '=', ';', '+']), s = new THREE.Sprite(new THREE.SpriteMaterial({ map: glyphs['c' + c] ??= glyph(c, pick(['#4fb3e8', '#5aa469', '#d9532f'])), transparent: true })); s.scale.setScalar(.34); s.position.set(k.x + rnd(-.1, .5), 1.05, k.z + .3); scene.add(s); bits.push({ m: s, v: new THREE.Vector3(rnd(.1, .7), rnd(.6, 1.1), .1), life: 2.2, age: 0, g: 0, spin: 0, grow: .1, sway: .5, x: 0 }); } return t > 2.4; }); d.set({ ey: 1, tilt: .12 }); letter('?', '#d9532f'); await d.wait(.8); d.set({ ey: -.8, tilt: 0 }); }
    d.set({ ...rest(), aL: 2.5, aR: 2.5 }); letter('!', '#5aa469'); await d.hop(.45); await d.wait(.4);
  }],
  ['search', () => pick(['Looking for the answer', 'It must be here somewhere']), async d => {
    const glass = tool(d, g => { mesh(tube(.03, .03, .34), C.lid, 0, .15, 0, g); mesh(new THREE.TorusGeometry(.2, .03, 12, 36), C.lid, 0, .5, 0, g); mesh(new THREE.CircleGeometry(.19, 30), mat(C.sky, { transparent: true, opacity: .35, side: 2 }), 0, .5, 0, g).castShadow = false; return g; });
    d.set({ fR: 1.5, aR: -.2 }); const p = things.plant.position, u = things.rug.position;
    await d.walk(p.x - .9, p.z + .8, 1.8); await d.face(p.x, p.z); d.set({ lean: .3 }); await d.wait(1); letter('?', '#d9532f'); d.set({ lean: 0 });
    await d.walk(u.x - .3, u.z - .2, 1.8); await d.you(); d.set({ lean: .5, ey: -1 }); await d.until(t => { st.x += Math.sin(t * 3) * .5 * dt; return t > 1.8; }); d.set({ lean: 0, ey: 0 });
    await d.walk(0, 2.1, 2); await d.you(); d.set({ lean: .15, aR: -.7, fR: 1.7 }); say('Is it you?'); await d.wait(1.6); d.set({ lean: 0, aR: 0, fR: 0 }); glass.visible = false;
    const s = d.thing(() => { const m = mesh(new THREE.IcosahedronGeometry(.22), mat(C.sun, { emissive: C.sun, emissiveIntensity: .5 }), 0, 0, 0); return m; }); say('Found it!'); d.set({ aL: 2.6, aR: 2.6, ey: 1 }); await d.until(t => { s.position.set(st.x, 2.05 + .08 * Math.sin(t * 4), st.z); s.rotation.y = t * 3; if (Math.random() < dt * 8) bit(ball(.03), C.sun, s.position, [rnd(-1, 1), rnd(-.5, 1), rnd(-1, 1)], .8); return t > 2.4; });
  }],
  ['crew', () => 'It called the tiny ones to help', async d => {
    const n = 6, z = 1, cols = [C.sky, C.sun, C.rose, C.leaf], g = d.thing(() => { const g = new THREE.Group(); for (let i = 0; i < n; i++) { const c = new THREE.Group(), b = body.clone(); b.scale.setScalar(.3); b.position.set(0, 0, 0); b.rotation.set(0, Math.PI / 2, 0); c.add(b); c.load = mesh(box(.3, .24, .3, .04), cols[i % 4], 0, .58, 0, c); g.add(c); } scene.add(g); return g; });
    const pile = []; mine.push(() => pile.forEach(p => scene.remove(p))); helmet(d); const tx = room.w / 2 - 1.35, W0 = -room.w / 2 - .6;
    await d.walk(-.5, -.5, 2.4); await d.you(.2); letter('!', '#d9532f'); d.set({ aR: 2 });
    await d.until(t => { let left = 0; g.children.forEach((c, i) => { const s = t * 1.5 - i * .75; let x = W0 + s; c.children[0].rotation.y = Math.PI / 2; if (x > tx - .3 && !c.done) { c.done = true; c.load.visible = false; pile.push(mesh(box(.3, .24, .3, .04), cols[i % 4], tx + [0, .32, .64, .16, .48, .32][i], .12 + [0, 0, 0, .24, .24, .48][i], z)); } if (c.done) { x = 2 * (tx - .3) - x; c.children[0].rotation.y = -Math.PI / 2; } c.position.set(x, Math.abs(Math.sin(t * 10 + i)) * .07, z + (c.done ? .4 : 0)); if (!c.done || x > W0) left++; }); pose.aR = 1.7 + .6 * Math.sin(t * 6); pose.ex = Math.sin(t); return !left; }, 25);
    d.set({ aL: 2.4, aR: 2.4 }); await d.hop(.4); d.set(rest()); await d.wait(.6);
  }],
  ['think', () => pick(['Thinking...', 'Do not disturb. Big thoughts']), async d => {
    d.set({ aL: .2, fR: 1.9, aR: -.6, ey: .6 }); for (const x of [.9, -.9, .6]) { await d.walk(x, .5, 1.5); if (rnd() < .6) letter('?', '#4fb3e8'); await d.wait(.3); } await d.you();
    const b = d.thing(() => { const g = new THREE.Group(); mesh(ball(.2), mat(0xfff0b8, { emissive: C.sun, emissiveIntensity: .9 }), 0, .1, 0, g); mesh(tube(.09, .07, .14), C.lid, 0, -.13, 0, g); scene.add(g); return g; }); say('An idea!'); d.set({ ...rest(), aL: 2.4, aR: 2.4, ey: 1 }); await d.until(t => { b.position.set(st.x, 1.95 + .06 * Math.sin(t * 5), st.z); b.scale.setScalar(Math.min(1, t * 5)); return t > 1.8; });
  }],
];
let built = Math.floor(rnd(BUILDS.length)), workLast = -1;
/** Shows work: `kind` when the app knows what Claude is doing, otherwise a different one each time. */
function work(kind) {
  let i = WORK.findIndex(w => w[0] === kind); if (i < 0) do i = Math.floor(rnd(WORK.length)); while (i === workLast); workLast = i;
  begin(WORK[i][2], WORK[i][1](), life);
}
/** The work is done: it brings the result as a present. */
function finish(then) {
  app.workUntil = 0;
  begin(async d => {
    const c = pick([C.sky, C.rose, C.leaf]), g = d.thing(() => { const g = new THREE.Group(); mesh(box(.8, .56, .6, .05), c, 0, .28, 0, g); mesh(box(.13, .58, .62, .02), 0xffffff, 0, .28, 0, g); g.top = new THREE.Group(); g.top.position.y = .6; mesh(box(.86, .14, .66, .04), c, 0, 0, 0, g.top); mesh(box(.14, .15, .68, .02), 0xffffff, 0, 0, 0, g.top); for (const s of [-1, 1]) { const b = mesh(new THREE.TorusGeometry(.11, .035, 10, 24), 0xffffff, s * .11, .14, 0, g.top); b.scale.y = .7; } g.add(g.top); body.add(g); return g; });
    g.position.set(0, .5, .85); st.x = room.w / 2 + .9; st.z = .4; st.goal = -1.5; d.set({ fL: 1.5, fR: 1.5, aL: -.3, aR: -.3 }); await d.walk(0, .5, 2.2); await d.you(); scene.add(g); g.position.set(st.x, .5, st.z + .85); await d.ease(.3, k => g.position.y = .5 * (1 - k)); d.set(rest()); await d.until(t => { g.rotation.z = .05 * Math.sin(t * 30); return t > .8; }); g.rotation.z = 0;
    const p = new THREE.Vector3(st.x, .8, st.z + .9); confetti(p, 60, 3.4); say('Done! This is for you'); d.set({ aL: 2.6, aR: 2.6, ey: .5 }); const h = d.thing(() => { const sh = new THREE.Shape(); sh.moveTo(0, -.3); sh.bezierCurveTo(-.55, .05, -.3, .45, 0, .2); sh.bezierCurveTo(.3, .45, .55, .05, 0, -.3); const m = mesh(new THREE.ExtrudeGeometry(sh, { depth: .1, bevelSize: .05, bevelThickness: .05, bevelSegments: 4 }), mat(C.rose, { roughness: .35 }), 0, 0, 0); return m; });
    d.hop(.5).catch(() => {}); await d.until(t => { const k = ease(Math.min(1, t / .9)); g.top.position.set(.75 * k, .6 + Math.sin(k * 3.1) * .8 - k * .5, 0); g.top.rotation.z = -1.9 * k; h.position.set(p.x, .4 + 1.75 * k + .06 * Math.sin(t * 3), p.z - .15); h.rotation.y = t * 1.8; h.scale.setScalar(.01 + k); return t > 4.5; });
  }, 'Coming!', then ?? life);
}

// ------------------------------------------------------------ choosing what to do
const seen = [];
let hourNow = -1, promise = null;
const life = () => { if (app.mode === 'wait') T < app.workUntil ? work() : asleep() ? nap() : live(); else if (app.mode === 'call') inCall(); };
const say = s => { $('say').textContent = s; };
function choose(wild) {
  const h = Math.floor(clock()), hh = h, w = DEEDS.map(([n, , like], i) => { const ago = seen.lastIndexOf(i); const again = ago < 0 ? 1.5 : clamp((seen.length - ago) / 9 - .1, 0, 1); return (wild ? (BIG.includes(n) ? 1 : 0) : Math.max(.02, like(hh))) * again; });
  let r = rnd(w.reduce((a, b) => a + b, 0)), i = 0; while ((r -= w[i]) > 0 && i < w.length - 1) i++;
  return i;
}
/** Ends what it does now, puts its props away, and starts something else. */
function begin(deed, words, then) {
  const no = ++turnNo; for (const j of [...jobs]) if (j.over()) { jobs.delete(j); j.no(new Stop()); }
  tidy(); say(words);
  deed(doer(no)).then(() => { if (no === turnNo) { tidy(); then(); } }, e => { if (!(e instanceof Stop)) { console.error(e); if (no === turnNo) { tidy(); setTimeout(live, 500); } } });
}
function tidy() { for (const f of mine.splice(0).reverse()) f(); pose = rest(); st.walking = 0; if (!floorY && !st.falling) st.up = 0; }
/** Idle: mostly calm. In between it does something, every few minutes something bigger, and first thing each day and hour a surprise. */
const BIG = ['balloon', 'cube', 'ceiling', 'tiny', 'cloud', 'magic', 'giant', 'cake', 'moonwalk', 'blocks', 'butterfly'];
let bigAt = 0, today = -1;
function live(wild = false) {
  const h = Math.floor(clock()), day = dress();
  if (h !== hourNow || T > bigAt) { wild = true; hourNow = h; }
  if (!wild && rest_ < 1) { rest_++; return begin(calm, pick(['', '', 'Just being here', 'La la la', 'Nothing to do. Lovely']), life); }
  rest_ = 0;
  let i = choose(wild);
  if (wild) { bigAt = T + rnd(150, 320); if (today !== day) { today = day; i = DEEDS.findIndex(d => d[0] === BIG[day * 7 % BIG.length]); } }
  seen.push(i); mood.energy = clamp(mood.energy - .05, .1, 1); mood.bored = wild ? .1 : clamp(mood.bored + .12 - (DEEDS[i][0] === 'bored' ? .7 : 0), 0, 1);
  begin(DEEDS[i][3], DEEDS[i][1](), life);
}
let rest_ = 0;
async function calm(d) {
  await d.you();
  for (let i = 0; i < rnd(3, 6); i++) {
    d.set({ ex: rnd(-1, 1), ey: rnd(-.4, .9), tilt: rnd(-.07, .07), lid: rnd() < .2 ? .35 : 0 }); if (rnd() < .3) st.goal = rnd(-.6, .6);
    await d.wait(rnd(1.2, 3)); if (rnd() < .2) { d.set({ aR: 1.1, fR: 1.9 }); await d.wait(.7); d.set({ aR: 0, fR: 0 }); }
  }
}
function hangUp() {
  begin(async d => { await d.you(); for (let i = 0; i < 4; i++) { d.set({ aR: 2.7 }); await d.wait(.17); d.set({ aR: 2 }); await d.wait(.17); } d.set(rest()); await d.wait(.3); }, 'Bye!', life);
}
// tap it: it reacts. Tap the floor: it comes to see
const ray = new THREE.Raycaster();
gl.domElement.addEventListener('pointerdown', e => {
  ray.setFromCamera(new THREE.Vector2(e.clientX / innerWidth * 2 - 1, 1 - e.clientY / innerHeight * 2), cam); if (st.call) return;
  if (asleep()) {
    st.pokedUntil = T + 180; st.slept = false;
    begin(async d => { d.set({ lid: .7, squash: .1 }); await d.wait(.6); d.set({ mouth: 1, aL: 2.3, aR: 2.3, squash: -.12 }); await d.wait(1.2); d.set(rest()); d.set({ lid: .3, tilt: .12 }); await d.wait(1.6); }, 'Hm? Is it morning?', life);
    return;
  }
  if (me.visible && ray.intersectObject(me, true).length) begin(pick([async d => { await d.you(.1); d.set({ squash: .3, lid: 1 }); await d.wait(.2); d.set({ squash: -.1, lid: 0, aL: 2.4, aR: 2.4 }); await d.hop(.7); await d.wait(.3); }, async d => { await d.until(t => { pose.tilt = .16 * Math.sin(t * 26); pose.lid = .9; pose.mouth = .7; return t > 1.2; }); }, async d => { await d.until(t => { st.goal += 14 * dt; return t > 1; }); st.goal = 0; await d.until(t => { pose.tilt = .3 * Math.sin(t * 5) * (1.6 - t); return t > 1.6; }); }]), pick(['Hey! That tickles', 'Hee hee', 'What? What?']), life);
  else { const f = ray.intersectObject(floor)[0]; if (f) begin(async d => { letter('?', '#d9532f'); await d.walk(f.point.x, f.point.z, 2.4); d.set({ ey: -1, lean: .2 }); await d.wait(1); await d.you(); d.set({ ey: 0, lean: 0, tilt: .15 }); await d.wait(.9); }, 'What is over there?', life); }
});

// ------------------------------------------------------------ every frame
let light = Math.max(.3, daylight());
function frame(step) {
  dt = step; T += dt;
  for (const j of [...jobs]) {
    if (!jobs.has(j)) continue;
    if (j.over()) { jobs.delete(j); j.no(new Stop()); continue; }
    j.t += dt; let end = j.t >= j.len;
    if (j.until) end = j.until(j.t) === true || end; else j.each?.(clamp(j.t / j.len, 0, 1));
    if (end) { jobs.delete(j); j.ok(); }
  }
  const k = 1 - Math.exp(-dt * 13); for (const p in pose) if (p !== 'turn') now[p] += ((pose[p] ?? 0) - now[p]) * (p === 'flip' ? 1 : k);
  st.face += turn(st.face, st.goal ?? 0) * (1 - Math.exp(-dt * 9));
  st.step += dt * st.walking * 6.5; const go = Math.min(1, st.walking), s = Math.sin(st.step);
  me.position.set(st.x, st.up + (now.flip ? 0 : 0), st.z); me.rotation.set(0, st.face, 0); me.scale.setScalar(Math.max(.001, st.size));
  const q = now.squash + .012 * Math.sin(T * 2.4); body.scale.set(1 + q * .5, 1 - q, 1 + q * .5); body.position.y = now.y + go * Math.abs(s) * .07;
  body.rotation.set(now.lean, 0, now.tilt + go * s * .05 + now.flip); legs.forEach((l, i) => l.rotation.x = go * .75 * Math.sin(st.step + (i % 2) * Math.PI));
  arms[0].rotation.set(-now.fL + go * s * .5, 0, -now.aL * .62); arms[1].rotation.set(-now.fR - go * s * .5, 0, now.aR * .62);
  if ((st.blink -= dt) < -.13) st.blink = rnd(1.5, 5); const shut = Math.max(now.lid, st.blink < 0 ? 1 : 0);
  eyes.forEach((e, i) => { e.scale.y = Math.max(.12, 1 - shut * .9); e.position.set((i ? .29 : -.29) + now.ex * .09, 1 + now.ey * .07 - shut * .03, .465); });
  mouth.scale.set(1 - now.mouth * .15, Math.max(.001, now.mouth * 1.9), 1); mouth.visible = now.mouth > .06; mouth.position.x = now.ex * .06;
  // the ball
  const b = things.ball, r = .27; if (!b.held) { b.v.y -= 12 * dt; b.position.addScaledVector(b.v, dt); const X = room.w / 2 - r; if (b.position.y < r) { b.position.y = r; b.v.y = b.v.y < -.8 ? -b.v.y * .62 : 0; b.v.x *= 1 - 1.1 * dt; b.v.z *= 1 - 1.1 * dt; } if (Math.abs(b.position.x) > X) { b.position.x = Math.sign(b.position.x) * X; b.v.x *= -.75; } if (b.position.z < room.back + r) { b.position.z = room.back + r; b.v.z *= -.75; } if (b.position.z > 2.3) { b.position.z = 2.3; b.v.z *= -.75; } b.rotation.z -= b.v.x / r * dt; b.rotation.x += b.v.z / r * dt; }
  for (let i = bits.length - 1; i >= 0; i--) { const p = bits[i]; p.age += dt; if (p.age > p.life) { p.m.removeFromParent(); p.m.material.dispose(); bits.splice(i, 1); continue; } p.v.y -= p.g * dt; p.m.position.addScaledVector(p.v, dt); if (p.sway) p.m.position.x += Math.sin(p.age * 3) * p.sway * dt; if (p.g && p.m.position.y < .02) { p.m.position.y = .02; p.v.set(0, 0, 0); p.spin = 0; if (p.m.geometry === plane) p.m.rotation.x = -1.57; } p.m.rotation.x += p.spin * dt; p.m.rotation.y += p.spin * .7 * dt; if (p.grow) p.m.scale.multiplyScalar(1 + p.grow * dt); p.m.material.opacity = Math.min(1, p.age * 6, (p.life - p.age) * 2); }
  things.time(); things.leaves.forEach((l, i) => l.rotation.y = .1 * Math.sin(T * 1.1 + i));
  const want = app.mode === 'wait' && asleep() ? 0 : Math.max(.3, daylight());   // evenings by lamplight, dark only while it sleeps
  light += (want - light) * (1 - Math.exp(-dt * 1.2));
  if (st.night !== light < .2) { st.night = light < .2; document.body.classList.toggle('night', st.night); }
  if (app.mode === 'wait' && !app.workUntil && asleep() !== st.slept) { st.slept = asleep(); st.slept ? nap() : live(true); }
  sky.intensity = .55 + 1.85 * light; sun.intensity = .15 + 1 * light; lamp.intensity = 7 * (1 - light) * (.6 + light); things.shade.material.emissiveIntensity = 1.3 * (1 - light); sky.color.setRGB(.55 + .45 * light, .55 + .45 * light, .8 + .2 * light);
  st.shake = Math.max(0, (st.shake || 0) - dt); const sh = steady ? 0 : st.shake * .12; cam.position.set(.25 * Math.sin(T * .13) + rnd(-sh, sh), cam.userData.y + .1 * Math.sin(T * .17) + rnd(-sh, sh), cam.userData.z); cam.lookAt(0, cam.userData.look, -.5);
  gl.render(scene, cam);
}
const steady = matchMedia('(prefers-reduced-motion: reduce)').matches;
// ------------------------------------------------------------ inside the app
// MascotScreen.java calls app.set(...) whenever one of these changes.
const app = { mode: '', muted: false, voice: false, tool: '', jobs: 0, workUntil: 0, fps: 60, silent: 0, busy: false };
const JOB = { look_at_screen: 'search', start_code_session: 'build', open_link: 'search', change_setting: 'build', type_text: 'type' };
app.set = n => {
  const o = { ...app }; Object.assign(app, n);
  if (app.voice) app.silent = 0;
  if (app.tool === 'start_code_session') app.code = true;
  gl.domElement.style.filter = app.mode === 'off' ? 'grayscale(1) brightness(.45)' : '';
  $('say').style.opacity = app.mode === 'off' ? 0 : 1;
  app.fps = app.mode === 'off' ? 5 : app.mode === 'wait' ? (asleep() ? 12 : 30) : 60;
  st.call = app.mode === 'call' || app.mode === 'calling' || app.mode === 'off';
  if (app.mode !== o.mode) {
    if (app.mode === 'off') begin(async d => { d.set({ lid: 1, squash: .24 }); for (;;) await d.wait(60); }, '', () => {});
    else if (app.mode === 'calling') begin(async d => { letter('!', '#d9532f'); await d.hop(.4, .3); await d.walk(0, 1.7, 3.6); await d.you(); for (;;) { d.set({ aR: 2.6 }); await d.wait(.25); d.set({ aR: 2 }); await d.wait(.25); } }, 'You called!', () => {});
    else if (app.mode === 'call') { app.at = app.jobs; app.code = false; app.silent = 0; inCall(); }
    else if (o.mode === 'call') { if (app.code) app.workUntil = T + 600; app.jobs !== app.at && !app.code ? finish(life) : hangUp(); }
    else life();
  } else if (app.mode === 'call') {
    if (app.tool && app.tool !== o.tool) inCall(JOB[app.tool] ?? 'think');
    else if (app.muted !== o.muted || (app.voice && app.busy)) inCall();
  }
};
function nap() { const i = DEEDS.findIndex(d => d[0] === 'nap'); seen.push(i); begin(DEEDS[i][3], DEEDS[i][1](), life); }
/** During a call: it moves along with the voices, and when nobody has spoken for a while it gets on with some work. */
function inCall(job) {
  app.busy = !!job;
  if (job) { const w = WORK.find(w => w[0] === job); return begin(w[2], w[1](), () => { app.silent = 0; inCall(app.tool ? pick(WORK)[0] : undefined); }); }
  begin(async d => {
    if (app.muted) { d.set({ fL: 2, fR: 2, aL: -.9, aR: -.9 }); await d.you(); for (;;) { d.set({ ex: rnd(-1, 1), tilt: rnd(-.08, .08) }); await d.wait(rnd(1, 2)); } }
    await d.walk(0, 1.7, 3); await d.you(); app.silent = 0; const k = rnd(3, 5);
    await d.until(t => {
      const v = app.voice; app.silent += dt; pose.mouth = v ? .25 + .75 * Math.abs(Math.sin(t * 9) * Math.sin(t * 3.7 + 1)) : 0; pose.aL = v ? .5 + .5 * Math.sin(t * k) : 0; pose.aR = v ? .5 - .5 * Math.sin(t * k * .8) : 0;
      pose.tilt = v ? .05 * Math.sin(t * 2) : .12 * Math.sin(t * .7); pose.lean = v ? 0 : .07; return app.silent > 7;
    }, 1e9);
    setTimeout(() => { if (app.mode === 'call' && !app.muted && !app.voice) { app.busy = true; const w = pick(WORK); begin(w[2], w[1](), () => inCall()); } });
  }, app.muted ? 'Not listening' : 'With you', () => {});
}

addEventListener('resize', resize);
resize();
let last = 0;
function loop(t) { requestAnimationFrame(loop); const s = (t - last) / 1000; if (s < 1 / (app.fps + 2)) return; last = t; frame(Math.min(.1, s)); }
dress();
st.slept = asleep();
if (!APP) app.set({ mode: 'wait' });
window.app = app;
window.room = { frame, dress, work, finish, WORK, DEEDS, st, app, seen, start: n => { const i = DEEDS.findIndex(d => d[0] === n); begin(DEEDS[i][3], DEEDS[i][1](), life); }, errors: [] };
if (!window.still) requestAnimationFrame(loop);

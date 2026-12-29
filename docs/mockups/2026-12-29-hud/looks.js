const C = { paper: [212, 204, 188], black: [10, 9, 7], red: [214, 69, 69], teal: [98, 178, 190], straw: [205, 180, 92] };
const rgba = (c, a = 1) => `rgba(${c[0]},${c[1]},${c[2]},${a})`;
const T = Math.PI * 2;

function text(g, s, x, y, color = rgba(C.paper), size = 16, align = 'center') {
  g.font = `${size}px RS`; g.textAlign = align; g.textBaseline = 'middle';
  g.fillStyle = rgba(C.black, 0.75); g.fillText(s, x + 1, y + 1);
  g.fillStyle = color; g.fillText(s, x, y);
}
function disc(g, x, y, r, fill) { g.beginPath(); g.arc(x, y, r, 0, T); g.fillStyle = fill; g.fill(); }
function ring(g, x, y, r, w, stroke, from = 0, to = T, back = false) {
  g.beginPath(); g.arc(x, y, r, from, to, back); g.lineWidth = w; g.strokeStyle = stroke; g.stroke();
}
function poly(g, pts, fill) { g.beginPath(); pts.forEach((p, i) => i ? g.lineTo(...p) : g.moveTo(...p)); g.closePath(); g.fillStyle = fill; g.fill(); }

const icon = {
  heart(g, x, y, s, c) {
    g.beginPath(); g.moveTo(x, y + s * .8); g.bezierCurveTo(x - s * 1.3, y - s * .1, x - s * .7, y - s, x, y - s * .35);
    g.bezierCurveTo(x + s * .7, y - s, x + s * 1.3, y - s * .1, x, y + s * .8); g.fillStyle = c; g.fill();
  },
  star(g, x, y, s, c) { poly(g, [[x, y - s], [x + s * .28, y - s * .28], [x + s, y], [x + s * .28, y + s * .28], [x, y + s], [x - s * .28, y + s * .28], [x - s, y], [x - s * .28, y - s * .28]], c); },
  boot(g, x, y, s, c) { poly(g, [[x - s * .55, y - s * .9], [x + s * .15, y - s * .9], [x + s * .15, y + s * .05], [x + s * .95, y + s * .35], [x + s * .95, y + s * .8], [x - s * .55, y + s * .8]], c); },
};

const low = s => s.hp / s.hpMax <= 0.25;
const parts = s => ({
  hp: { v: s.hp / s.hpMax, was: s.was / s.hpMax, n: Math.round(s.hp), c: C.red },
  pray: { v: s.pray / s.prayMax, n: Math.round(s.pray), c: C.teal, on: s.prayOn },
  run: { v: s.run / 100, n: Math.round(s.run), c: C.straw, on: s.runOn },
});

function liquid(g, x, y, r, p, alpha = .88) {
  disc(g, x, y, r, rgba(C.black, .58));
  g.save(); g.beginPath(); g.arc(x, y, r - 1, 0, T); g.clip();
  const top = v => y + r - 2 * r * v;
  if (p.was > p.v) { g.fillStyle = rgba(C.paper, .75); g.fillRect(x - r, top(p.was), 2 * r, top(p.v) - top(p.was)); }
  g.fillStyle = rgba(p.c, alpha); g.fillRect(x - r, top(p.v), 2 * r, 2 * r);
  if (p.v > 0 && p.v < 1) { g.fillStyle = rgba(C.paper, .35); g.fillRect(x - r, top(p.v), 2 * r, 1); }
  g.restore();
}

function brush(g, x, y, r, heavy, part, color, alpha) {
  const FROM = 235, SWEEP = 318, N = 72, steps = Math.max(1, Math.round(N * part));
  const edge = (t, half) => {
    const press = Math.min(1, .45 + t * 5) * (1 - .72 * t * t), a = (FROM - SWEEP * t) * Math.PI / 180;
    const rad = r + r * .05 * Math.sin(t * T) + half * press;
    return [x + rad * Math.cos(a), y - rad * Math.sin(a)];
  };
  const pts = []; for (let i = 0; i <= steps; i++) pts.push(edge(i / N, heavy / 2)); for (let i = steps; i >= 0; i--) pts.push(edge(i / N, -heavy / 2));
  poly(g, pts, rgba(color, alpha));
}

const looks = [
  {
    id: 'orbs', name: 'Orbs', from: 'Your first picture, without the statues',
    draw(g, s, at) {
      const p = parts(s), y = at.y - 34;
      for (const [q, x, r] of [[p.hp, at.x - 84, 32], [p.pray, at.x + 84, 32], [p.run, at.x, 19]]) {
        liquid(g, x, y, r, q); ring(g, x, y, r, 1.5, rgba(C.paper, .65));
        if (q.on) ring(g, x, y, r + 4, 2, rgba(q.c, .95));
        text(g, q.n, x, y, rgba(C.paper), r > 20 ? 16 : 16);
      }
      if (low(s)) ring(g, at.x - 84, y, 36, 2, rgba(C.red, .95));
      return { run: [at.x, y], pray: [at.x + 84, y] };
    },
  },
  {
    id: 'carved', name: 'Carved orbs', from: 'Your first picture, in RuneScape bronze and stone',
    draw(g, s, at) {
      const p = parts(s), y = at.y - 38, L = at.x - 104, R = at.x + 104;
      const stone = g.createLinearGradient(0, y - 10, 0, y + 26); stone.addColorStop(0, '#6f675a'); stone.addColorStop(.5, '#4b453b'); stone.addColorStop(1, '#2a261f');
      poly(g, [[L, y + 4], [at.x - 40, y + 4], [at.x - 26, y - 6], [at.x + 26, y - 6], [at.x + 40, y + 4], [R, y + 4], [R, y + 26], [at.x + 30, y + 26], [at.x + 18, y + 34], [at.x - 18, y + 34], [at.x - 30, y + 26], [L, y + 26]], '#15120d');
      poly(g, [[L, y + 6], [at.x - 39, y + 6], [at.x - 25, y - 4], [at.x + 25, y - 4], [at.x + 39, y + 6], [R, y + 6], [R, y + 24], [at.x + 29, y + 24], [at.x + 17, y + 32], [at.x - 17, y + 32], [at.x - 29, y + 24], [L, y + 24]], stone);
      g.fillStyle = 'rgba(255,240,200,.16)'; g.fillRect(L + 34, y + 7, at.x - 42 - L - 34, 1); g.fillRect(at.x + 42, y + 7, R - 34 - at.x - 42, 1);
      for (const side of [-1, 1]) for (const k of [0, 1, 2]) {
        const cx = at.x + side * (50 + k * 9); poly(g, [[cx, y + 11], [cx + 3, y + 15], [cx, y + 19], [cx - 3, y + 15]], k === 1 ? '#c49a45' : '#2a261f');
      }
      for (const [q, x, r] of [[p.hp, L, 31], [p.pray, R, 31], [p.run, at.x, 17]]) {
        const w = r > 20 ? 7 : 5, b = g.createLinearGradient(x - r, y - r, x + r, y + r);
        b.addColorStop(0, '#e2bd6c'); b.addColorStop(.35, '#96703a'); b.addColorStop(.65, '#5a4020'); b.addColorStop(1, '#a98245');
        disc(g, x, y, r + w + 1.5, '#15120d'); disc(g, x, y, r + w, b); disc(g, x, y, r + 1.5, '#15120d');
        liquid(g, x, y, r, q, .95);
        const glass = g.createRadialGradient(x - r * .35, y - r * .5, 1, x, y, r); glass.addColorStop(0, 'rgba(255,255,255,.34)'); glass.addColorStop(.45, 'rgba(255,255,255,.04)'); glass.addColorStop(1, 'rgba(0,0,0,.42)');
        disc(g, x, y, r, glass);
        if (q.on) ring(g, x, y, r + 1, 2, rgba(q.c, 1));
        if (r > 20) for (const a of [45, 135, 225, 315]) disc(g, x + (r + w / 2) * Math.cos(a * Math.PI / 180), y + (r + w / 2) * Math.sin(a * Math.PI / 180), 1.8, '#2a1d0c');
        text(g, q.n, x, y, '#fff3d0');
      }
      if (low(s)) ring(g, L, y, 32, 2.5, '#ff6a5a');
      return { run: [at.x, y], pray: [R, y] };
    },
  },
  {
    id: 'enso', name: 'Enso', from: 'The damage look you liked most',
    draw(g, s, at) {
      const p = parts(s), y = at.y - 34;
      for (const [q, x, r, h] of [[p.hp, at.x - 76, 28, 9], [p.pray, at.x + 76, 28, 9], [p.run, at.x, 17, 5]]) {
        disc(g, x, y, r + h / 2 + 1, rgba(C.black, .3));
        brush(g, x, y, r, h * .55, 1, C.paper, .2);
        if (q.was > q.v) brush(g, x, y, r, h, q.was, C.paper, .8);
        brush(g, x, y, r, h + 2, q.v, C.black, .5); brush(g, x, y, r, h, q.v, q.c, .96);
        if (q.on) disc(g, x, y + r * .62, 2, rgba(q.c));
        text(g, q.n, x, y, q === p.hp && low(s) ? rgba([255, 120, 110]) : rgba(C.paper));
      }
      return { run: [at.x, y], pray: [at.x + 76, y] };
    },
  },
  {
    id: 'arcs', name: 'Arcs', from: 'Your fourth picture: around the crosshair, read without looking down', around: true,
    draw(g, s, at) {
      const p = parts(s), { x, y } = at.eye, r = 122, d = Math.PI / 180;
      const arc = (q, from, to, w) => {
        const a = v => from + (to - from) * v, back = to < from;
        g.lineCap = 'butt'; ring(g, x, y, r, w + 2, rgba(C.black, .42), from, to, back); ring(g, x, y, r, w, rgba(C.paper, .16), from, to, back);
        if (q.was > q.v) ring(g, x, y, r, w, rgba(C.paper, .8), a(q.v), a(q.was), back);
        if (q.v > 0) ring(g, x, y, r, w, rgba(q.c, .92), from, a(q.v), back);
      };
      arc(p.hp, 140 * d, 220 * d, 6); arc(p.pray, 40 * d, -40 * d, 6); arc(p.run, 104 * d, 76 * d, 4);
      const px = r * Math.cos(40 * d), py = r * Math.sin(40 * d) + 15;
      text(g, p.hp.n, x - px, y + py, low(s) ? rgba([255, 120, 110]) : rgba(C.paper)); text(g, p.pray.n, x + px, y + py); text(g, p.run.n, x, y + r + 15);
      if (p.pray.on) disc(g, x + px + 18, y + py, 2.5, rgba(C.teal)); if (p.run.on) disc(g, x + 18, y + r + 15, 2.5, rgba(C.straw));
      return { run: [x, y + r + 8], pray: [x + px, y + py] };
    },
  },
  {
    id: 'horizon', name: 'Horizon', from: 'New: one line that shrinks towards its middle',
    draw(g, s, at) {
      const p = parts(s), y = at.y - 22, gap = 30, len = 128;
      const half = (q, side) => {
        const bar = (v, c, a, h) => { g.fillStyle = rgba(c, a); const w = len * v; g.fillRect(side < 0 ? at.x - gap - w : at.x + gap, y - h / 2, w, h); };
        bar(1, C.black, .5, 5); bar(1, C.paper, .3, 1); if (q.was > q.v) bar(q.was, C.paper, .85, 3); bar(q.v, q.c, 1, 3);
        text(g, q.n, at.x + side * (gap + len * q.v - 9 * (q.v > .12 ? 1 : -1)), y - 13, side < 0 && low(s) ? rgba([255, 120, 110]) : rgba(C.paper));
        if (q.on) disc(g, at.x + side * (gap + len + 7), y, 2.5, rgba(q.c));
      };
      half(p.hp, -1); half(p.pray, 1);
      disc(g, at.x, y, 17, rgba(C.black, .45)); ring(g, at.x, y, 17, 1, rgba(C.paper, .3));
      ring(g, at.x, y, 17, p.run.on ? 3 : 1.5, rgba(C.straw, p.run.on ? 1 : .75), -Math.PI / 2, -Math.PI / 2 + T * p.run.v);
      text(g, p.run.n, at.x, y);
      return { run: [at.x, y], pray: [at.x + gap + 40, y] };
    },
  },
  {
    id: 'bars', name: 'Bars', from: 'Your second and fifth pictures',
    draw(g, s, at) {
      const p = parts(s), w = 236, x = at.x - w / 2, y = at.y - 50;
      g.fillStyle = rgba(C.black, .6); g.fillRect(x - 3, y - 3, w + 6, 46);
      const bar = (q, top, h) => {
        g.fillStyle = rgba(q.c, .16); g.fillRect(x, top, w, h);
        if (q.was > q.v) { g.fillStyle = rgba(C.paper, .8); g.fillRect(x, top, w * q.was, h); }
        g.fillStyle = rgba(q.c, .9); g.fillRect(x, top, w * q.v, h);
        if (q.on) { g.fillStyle = rgba(C.paper, .9); g.fillRect(x, top, 2, h); g.fillRect(x + w - 2, top, 2, h); }
      };
      bar(p.hp, y, 18); bar(p.run, y + 20, 4); bar(p.pray, y + 26, 14);
      text(g, `${p.hp.n} / ${s.hpMax}`, at.x, y + 9); text(g, `${p.pray.n} / ${s.prayMax}`, at.x, y + 33);
      icon.boot(g, x - 20, y + 20, 8, rgba(p.run.on ? C.straw : C.paper, p.run.on ? 1 : .6)); icon.star(g, x + w + 20, y + 20, 9, rgba(p.pray.on ? C.teal : C.paper, p.pray.on ? 1 : .6));
      return { run: [x - 20, y + 20], pray: [x + w + 20, y + 20] };
    },
  },
  {
    id: 'seals', name: 'Seals', from: 'Your last picture: count them instead of reading a number',
    draw(g, s, at) {
      const p = parts(s), y = at.y - 34, n = 5, size = 13, step = 17;
      const cells = (q, side) => {
        for (let i = 0; i < n * 2; i++) {
          const col = i % n, row = Math.floor(i / n), left = at.x + side * (40 + col * step) - (side < 0 ? size : 0), top = y - 16 + row * step;
          const f = v => Math.max(0, Math.min(1, v * n * 2 - i));
          g.fillStyle = rgba(C.black, .55); g.beginPath(); g.roundRect(left - 1, top - 1, size + 2, size + 2, 3); g.fill();
          g.lineWidth = 1; g.strokeStyle = rgba(q.c, .5); g.beginPath(); g.roundRect(left + .5, top + .5, size - 1, size - 1, 2); g.stroke();
          const fill = (v, c) => { if (v <= 0) return; g.fillStyle = c; const w = size * v; g.beginPath(); g.roundRect(side < 0 ? left + size - w : left, top, w, size, Math.min(2, w / 2)); g.fill(); };
          if (q.was > q.v) fill(f(q.was), rgba(C.paper, .85)); fill(f(q.v), rgba(q.c, .95));
        }
        if (q.on) { g.fillStyle = rgba(q.c); g.fillRect(at.x + side * 40 - (side < 0 ? n * step - 4 : 0), y + 21, n * step - 4, 2); }
      };
      cells(p.hp, -1); cells(p.pray, 1);
      disc(g, at.x, y, 17, rgba(C.black, .5)); ring(g, at.x, y, 17, 2, rgba(C.straw, .25)); ring(g, at.x, y, 17, 2, rgba(C.straw, p.run.on ? 1 : .7), -Math.PI / 2, -Math.PI / 2 + T * p.run.v);
      icon.boot(g, at.x - 1, y, 8, rgba(p.run.on ? C.straw : C.paper, p.run.on ? 1 : .65));
      return { run: [at.x, y], pray: [at.x + 72, y] };
    },
  },
  {
    id: 'winged', name: 'Winged plate', from: 'Your last picture, at the game\'s own pixel size',
    draw(g, s, at) {
      const p = parts(s), W = 172, H = 40, Z = 2, cx = W / 2;
      const c = document.createElement('canvas'); c.width = W; c.height = H; const q = c.getContext('2d'), im = q.createImageData(W, H);
      const put = (x, y, col) => { if (x < 0 || y < 0 || x >= W || y >= H) return; const i = (y * W + x) * 4; im.data.set([...col, 255], i); };
      const both = (x, y, a, b = a) => { put(cx - 1 - x, y, a); put(cx + x, y, b); };
      const K = [24, 18, 10], G1 = [240, 206, 112], G2 = [190, 142, 58], G3 = [112, 78, 34], bg = [44, 38, 32];
      for (let x = 12; x < 84; x++) {
        const t = (x - 12) / 72, top = Math.round(12 - t * 5), h = Math.max(3, Math.round(15 - t * 13));
        for (let k = -1; k <= h; k++) both(x, top + k, k === -1 || k === h ? K : k === 0 ? G1 : k === 1 ? G2 : k === h - 1 ? G3 : bg);
      }
      for (let x = 20; x < 66; x++) for (let k = 0; k < 4; k++) { const t = (x - 12) / 72, y = Math.round(12 - t * 5) + 3 + k, h = Math.round(15 - t * 13); if (3 + k >= h - 1) continue;
        const v = (x - 20) / 46, shade = m => m.map(z => Math.min(255, Math.round(z * (k === 0 ? 1.25 : k === 3 ? .72 : 1))));
        both(x, y, v < p.hp.v ? shade(C.red) : v < p.hp.was ? C.paper : [30, 14, 12], v < p.pray.v ? shade(C.teal) : [12, 24, 28]); }
      for (let x = 14; x < 44; x++) { const y = 25 + Math.round((x - 14) * -.12), h = Math.max(1, 4 - Math.floor((x - 14) / 9)); for (let k = 0; k < h + 2; k++) both(x, y + k, k === 0 || k === h + 1 ? K : k === 1 ? G2 : G3); }
      for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) { const dx = x - cx + .5, dy = y - 18.5, r = Math.hypot(dx, dy);
        if (r < 17.5) put(x, y, r > 16.4 ? K : r > 13.4 ? (dx + dy < -6 ? G1 : dx + dy > 8 ? G3 : G2) : r > 12.4 ? K : dy > 12.4 - 24.8 * p.run.v ? (p.run.on ? [196, 160, 66] : [128, 110, 66]) : [34, 29, 22]); }
      q.putImageData(im, 0, 0); g.imageSmoothingEnabled = false; const left = Math.round(at.x - W * Z / 2), top = Math.round(at.y - H * Z); g.drawImage(c, left, top, W * Z, H * Z); g.imageSmoothingEnabled = true;
      const y = top + 37; text(g, p.run.n, at.x, y, '#fff3d0');
      text(g, p.hp.n, at.x - 66, top + 62, low(s) ? rgba([255, 120, 110]) : '#fff3d0'); text(g, p.pray.n, at.x + 66, top + 62, '#fff3d0'); if (p.pray.on) icon.star(g, at.x + 84, top + 62, 5, rgba(C.teal));
      return { run: [at.x, y], pray: [at.x + 66, y] };
    },
  },
];

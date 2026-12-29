const mix = (a, b, t) => a.map((v, i) => Math.round(v + (b[i] - v) * t));
const lowText = s => low(s) ? rgba([255, 120, 110]) : rgba(C.paper);
const three = (p, x, d) => [[p.hp, x - d, 1], [p.run, x, .68], [p.pray, x + d, 1]];
const jitter = i => Math.abs(Math.sin(i * 127.1 + 3.7) * 43758.5) % 1;

function flame(g, x, y, h, c, t, seed) {
  const sway = Math.sin(t * 5 + seed) * h * .07 + Math.sin(t * 11.3 + seed * 2) * h * .04, k = h * (1 + Math.sin(t * 8.1 + seed) * .06);
  const glow = g.createRadialGradient(x, y - k * .45, 0, x, y - k * .45, k * 1.9); glow.addColorStop(0, rgba(c, .5)); glow.addColorStop(1, rgba(c, 0)); disc(g, x, y - k * .45, k * 1.9, glow);
  for (const [z, col] of [[1, rgba(c, .95)], [.58, rgba(mix(c, [255, 250, 225], .75), 1)]]) {
    g.beginPath(); g.moveTo(x + sway * z * 1.6, y - k * z); g.bezierCurveTo(x + k * .1, y - k * z * .62, x + k * .36 * z, y - k * z * .4, x + k * .24 * z, y - k * .08);
    g.quadraticCurveTo(x, y + k * .06, x - k * .24 * z, y - k * .08); g.bezierCurveTo(x - k * .36 * z, y - k * z * .4, x - k * .1, y - k * z * .62, x + sway * z * 1.6, y - k * z); g.fillStyle = col; g.fill();
  }
}

function shards(g, x, y, r, n, q, t) {
  const cut = i => (i + (jitter(i + n) - .5) * .5) / n * T - Math.PI / 2, mid = [x + r * .12, y - r * .08];
  const edge = i => { const a = cut(i % n) + (i >= n ? T : 0), b = a + (jitter(i + 9) - .5) * .5; return { a, bend: [mid[0] + r * .5 * Math.cos(b), mid[1] + r * .5 * Math.sin(b)] }; };
  const piece = (i, out) => {
    const e = edge(i), f = edge(i + 1), m = (e.a + f.a) / 2, ox = Math.cos(m) * out, oy = Math.sin(m) * out + out * out * .03;
    g.beginPath(); g.moveTo(mid[0] + ox, mid[1] + oy); g.lineTo(e.bend[0] + ox, e.bend[1] + oy); g.arc(x + ox, y + oy, r, e.a, f.a); g.lineTo(f.bend[0] + ox, f.bend[1] + oy); g.closePath();
  };
  disc(g, x, y, r, rgba(C.black, .42)); ring(g, x, y, r, 1, rgba(C.paper, .28));
  const whole = q.v >= .999, glaze = g.createRadialGradient(x - r * .4, y - r * .5, 1, x, y, r * 1.1); glaze.addColorStop(0, rgba(mix(q.c, [255, 255, 255], .35))); glaze.addColorStop(.45, rgba(q.c)); glaze.addColorStop(1, rgba(mix(q.c, [0, 0, 0], .45)));
  if (whole) disc(g, x, y, r, glaze);
  for (let i = 0; !whole && i < n; i++) {
    const has = Math.max(0, Math.min(1, q.v * n - i)), had = q.was > q.v ? Math.max(0, Math.min(1, q.was * n - i)) : 0;
    if (had > has) { const out = Math.min(14, t * 16); g.globalAlpha *= .85; piece(i, out); g.fillStyle = rgba(C.paper, .8); g.fill(); g.globalAlpha /= .85; }
    if (has > 0) { const a = g.globalAlpha; g.globalAlpha = a * (.3 + .7 * has); piece(i, 0); g.fillStyle = glaze; g.fill(); g.lineJoin = 'round'; g.lineWidth = r > 25 ? 1.8 : 1.3; g.strokeStyle = '#efc65c'; g.stroke(); g.globalAlpha = a; }
  }
  disc(g, x, y, r * .42, rgba(C.black, .72)); ring(g, x, y, r * .42, 1, '#efc65c');
}

function flower(g, x, y, r, n, q, pointed, t) {
  const petal = (i, dx = 0, dy = 0, spin = 0) => {
    const a = i / n * T - Math.PI / 2 + spin, w = r * (pointed ? .3 : .34), at = (d, s) => [x + dx + d * Math.cos(a) - s * Math.sin(a), y + dy + d * Math.sin(a) + s * Math.cos(a)];
    g.beginPath(); g.moveTo(...at(r * .34, 0)); g.bezierCurveTo(...at(r * .5, w), ...at(r * (pointed ? .8 : 1), w), ...at(r, pointed ? 0 : w * .25));
    if (!pointed) g.lineTo(...at(r * .93, 0)), g.lineTo(...at(r, -w * .25)); g.bezierCurveTo(...at(r * (pointed ? .8 : 1), -w), ...at(r * .5, -w), ...at(r * .34, 0)); g.closePath();
  };
  disc(g, x, y, r + 2, rgba(C.black, .34));
  for (let i = 0; i < n; i++) {
    const has = Math.max(0, Math.min(1, q.v * n - i)), had = q.fell > q.v ? Math.max(0, Math.min(1, q.fell * n - i)) : 0;
    petal(i); g.lineWidth = 1; g.strokeStyle = rgba(q.c, .4); g.stroke();
    if (has > 0) { petal(i); g.fillStyle = rgba(mix(q.c, [255, 255, 255], i % 2 ? .12 : 0), .25 + .72 * has); g.fill(); }
    if (had > has && t < 1.3) { const a = g.globalAlpha; g.globalAlpha = a * Math.max(0, 1 - t / 1.3); petal(i, Math.sin(t * 5 + i) * 7, t * t * 34, t * 1.2 * (i % 2 ? 1 : -1)); g.fillStyle = rgba(mix(q.c, C.paper, .4)); g.fill(); g.globalAlpha = a; }
  }
  disc(g, x, y, r * .4, rgba(C.black, .72));
}

const second = [
  {
    id: 'candles', name: 'Candles', from: 'Glossary: in praise of shadows. They burn down, and a lit flame means it is on', alive: true,
    draw(g, s, at) {
      const p = parts(s), foot = at.y - 20;
      for (const [q, x, z] of three(p, at.x, 66)) {
        const w = 22 * z, full = 58 * (z < 1 ? .62 : 1), h = Math.max(3, full * q.v), top = foot - h, isHp = q === p.hp;
        g.fillStyle = rgba(C.black, .32); g.fillRect(x - w / 2, foot - full, w, full); g.fillStyle = rgba(C.paper, .4); g.fillRect(x - w / 2 - 3, foot - full, w + 6, 1);
        if (q.was > q.v) { g.fillStyle = rgba(C.paper, .8); g.fillRect(x - w / 2, foot - full * q.was, w, full * (q.was - q.v)); }
        const wax = g.createLinearGradient(x - w / 2, 0, x + w / 2, 0); wax.addColorStop(0, rgba(mix(q.c, [255, 255, 255], .28))); wax.addColorStop(.4, rgba(q.c)); wax.addColorStop(1, rgba(mix(q.c, [0, 0, 0], .42)));
        g.fillStyle = wax; g.beginPath(); g.roundRect(x - w / 2, top, w, h, [3, 3, 0, 0]); g.fill();
        if (h > 14) { g.beginPath(); g.roundRect(x - w / 2 - 1.5, top + 1, 4.5 * z, Math.min(h - 4, 13), 3); g.roundRect(x + w * .16, top + 1, 4 * z, Math.min(h - 4, 8), 3); g.fillStyle = rgba(mix(q.c, [255, 255, 255], .2)); g.fill(); }
        g.beginPath(); g.ellipse(x, foot + 1, w * .95, 4, 0, 0, T); g.fillStyle = '#1a1510'; g.fill(); g.lineWidth = 1.5; g.strokeStyle = '#a98245'; g.stroke();
        g.fillStyle = '#1c1712'; g.fillRect(x - .75, top - 5, 1.5, 6);
        if ((isHp && s.hp > 0) || q.on) flame(g, x, top - 3, (isHp ? 20 * (s.age < .45 ? .35 + s.age : 1) * (low(s) ? .75 : 1) : 19 * z), isHp ? [240, 140, 50] : q === p.pray ? [96, 200, 225] : [242, 190, 70], s.t, x);
        else { g.strokeStyle = rgba(C.paper, .35); g.lineWidth = 1; g.beginPath(); g.moveTo(x, top - 6); g.bezierCurveTo(x + 4, top - 11, x - 4, top - 15, x + 1, top - 21); g.stroke(); }
        text(g, q.n, x, foot + 14, isHp ? lowText(s) : rgba(C.paper));
      }
      return { run: [at.x, foot - 14], pray: [at.x + 66, foot - 22] };
    },
  },
  {
    id: 'vials', name: 'Vials', from: 'Glossary: diegetic UI, weight. Potions you already know, and they slosh when you turn', alive: true,
    draw(g, s, at) {
      const p = parts(s), foot = at.y - 6;
      for (const [q, x, z] of three(p, at.x, 62)) {
        const r = 24 * z, cy = foot - r, neck = 7 * z, lip = cy - r - 13 * z;
        const glass = new Path2D(); glass.moveTo(x - neck, lip); glass.lineTo(x - neck, cy - r * .92); glass.bezierCurveTo(x - r * 1.3, cy - r * .55, x - r * 1.18, foot, x - r * .55, foot); glass.lineTo(x + r * .55, foot); glass.bezierCurveTo(x + r * 1.18, foot, x + r * 1.3, cy - r * .55, x + neck, cy - r * .92); glass.lineTo(x + neck, lip); glass.closePath();
        g.fillStyle = rgba(C.black, .5); g.fill(glass); g.save(); g.clip(glass);
        const span = foot - (cy - r * .92), y = v => foot - span * v, tilt = s.tilt * r * .9;
        const fill = (v, c) => { if (v <= 0) return; g.beginPath(); g.moveTo(x - r * 1.3, y(v) - tilt); g.quadraticCurveTo(x, y(v) + Math.sin(s.t * 3 + x) * Math.min(2, Math.abs(tilt)), x + r * 1.3, y(v) + tilt); g.lineTo(x + r * 1.3, foot + 40); g.lineTo(x - r * 1.3, foot + 40); g.closePath(); g.fillStyle = c; g.fill(); };
        if (q.was > q.v) fill(q.was, rgba(C.paper, .75)); fill(q.v, rgba(q.c, .93));
        if (q.on) for (let i = 0; i < 4; i++) { const k = (s.t * .5 + i * .27) % 1; disc(g, x + Math.sin(i * 2.4 + s.t) * r * .5, foot - span * q.v * k, 1.5 * z + .5, rgba([255, 255, 255], .55 * (1 - k))); }
        g.fillStyle = 'rgba(255,255,255,.2)'; g.beginPath(); g.ellipse(x - r * .55, cy - r * .1, r * .13, r * .48, .3, 0, T); g.fill(); g.restore();
        g.lineWidth = 1.6; g.strokeStyle = rgba(q === p.hp && low(s) ? [255, 120, 110] : C.paper, .75); g.stroke(glass);
        g.fillStyle = rgba(C.paper, .8); g.fillRect(x - neck - 2, lip - 1, neck * 2 + 4, 2.5);
        const open = q.on, cork = (cx, cyy, a) => { g.save(); g.translate(cx, cyy); g.rotate(a); g.fillStyle = '#9a6f3c'; g.beginPath(); g.roundRect(-neck * .85, -9 * z, neck * 1.7, 9 * z, 2); g.fill(); g.fillStyle = 'rgba(255,240,200,.25)'; g.fillRect(-neck * .85, -9 * z, neck * 1.7, 1.5); g.restore(); };
        if (q !== p.hp && open) cork(x + r + 5 * z, foot, 1.35); else cork(x, lip, 0);
        text(g, q.n, x, cy + r * .28, '#fff8e6');
      }
      return { run: [at.x, foot - 17], pray: [at.x + 62, foot - 26] };
    },
  },
  {
    id: 'kintsugi', name: 'Kintsugi', from: 'Glossary: repair that shows the break. A whole plate is full health; hits knock pieces out',
    draw(g, s, at) {
      const p = parts(s), y = at.y - 36;
      for (const [q, x, r, n] of [[p.hp, at.x - 80, 33, 12], [p.pray, at.x + 80, 33, 12], [p.run, at.x, 19, 7]]) {
        shards(g, x, y, r, n, q, s.age); if (q.on) ring(g, x, y, r + 4, 2, rgba(q.c, .95)); text(g, q.n, x, y, q === p.hp ? lowText(s) : '#fff8e6');
      }
      return { run: [at.x, y], pray: [at.x + 80, y] };
    },
  },
  {
    id: 'petals', name: 'Petals', from: 'Glossary: mono no aware, how things pass. A hit makes petals fall',
    draw(g, s, at) {
      const p = parts(s), y = at.y - 38; p.hp.fell = s.age < 1.3 ? s.before / s.hpMax : 0;
      flower(g, at.x - 78, y, 34, 10, p.hp, false, s.age); flower(g, at.x + 78, y, 34, 10, p.pray, true, 9); flower(g, at.x, y, 21, 5, p.run, true, 9);
      for (const [q, x, r] of [[p.pray, at.x + 78, 34], [p.run, at.x, 21]]) if (q.on) ring(g, x, y, r + 5, 1.5, rgba(q.c, .95));
      text(g, p.hp.n, at.x - 78, y, lowText(s)); text(g, p.pray.n, at.x + 78, y); text(g, p.run.n, at.x, y);
      return { run: [at.x, y], pray: [at.x + 78, y] };
    },
  },
  {
    id: 'scrolls', name: 'Paper slips', from: 'Glossary: vertical writing and one red seal. They hang at the side, out of the way', side: true,
    draw(g, s, at) {
      const p = parts(s), { x: X, y: Y } = at.side;
      g.fillStyle = rgba(C.black, .5); g.fillRect(X - 8, Y - 1, 128, 4); g.fillStyle = '#a98245'; g.fillRect(X - 8, Y, 128, 2);
      for (const [q, x, h, stampY] of [[p.hp, X, 146], [p.run, X + 42, 92], [p.pray, X + 84, 146]]) {
        const w = 28, top = Y + 9; g.fillStyle = '#a98245'; g.fillRect(x + w / 2 - .5, Y + 2, 1, 7);
        g.fillStyle = rgba(C.black, .35); g.fillRect(x + 2, top + 2, w, h); g.fillStyle = '#ddd2b6'; g.fillRect(x, top, w, h);
        const ink = v => h * v; if (q.was > q.v) { g.fillStyle = rgba(mix(q.c, C.paper, .62)); g.fillRect(x, top + h - ink(q.was), w, ink(q.was)); }
        g.fillStyle = rgba(q === p.run ? [186, 152, 62] : q.c, .92); g.beginPath(); g.moveTo(x, top + h); g.lineTo(x, top + h - ink(q.v));
        for (let i = 1; i <= 7; i++) g.lineTo(x + i * w / 7, top + h - ink(q.v) + (q.v > .03 && q.v < .99 ? (jitter(i + h) - .5) * 5 : 0)); g.lineTo(x + w, top + h); g.fill();
        const digits = String(q.n).split(''); g.font = '22px RS'; g.textAlign = 'center'; g.textBaseline = 'middle';
        digits.forEach((d, i) => { g.fillStyle = q === p.hp && low(s) ? '#a01818' : '#1c1712'; g.fillText(d, x + w / 2 + .5, top + 16 + i * 19); });
        if (q.on) { g.fillStyle = '#b3261e'; g.beginPath(); g.roundRect(x + 7, top + h - 22, 14, 14, 2); g.fill(); (q === p.run ? icon.boot : icon.star)(g, x + 14, top + h - 15, 4.5, '#f3e8d0'); }
      }
      return { run: [X + 56, Y + 60], pray: [X + 98, Y + 128] };
    },
  },
  {
    id: 'numerals', name: 'Numerals', from: 'Glossary: scale contrast, less but better. The number itself is the gauge',
    draw(g, s, at) {
      const p = parts(s), base = at.y - 14;
      for (const [q, x, size] of [[p.hp, at.x - 82, 58], [p.pray, at.x + 82, 58], [p.run, at.x, 30]]) {
        g.font = `700 ${size}px "Helvetica Neue", Helvetica, Arial`; g.textAlign = 'center'; g.textBaseline = 'alphabetic'; g.lineJoin = 'round';
        const cap = size * .72, layer = (from, to, fill) => { g.save(); g.beginPath(); g.rect(x - 60, base - cap * to - (to >= 1 ? 4 : 0), 120, cap * (to - from) + (to >= 1 ? 4 : 0) + (from <= 0 ? 4 : 0)); g.clip(); g.fillStyle = fill; g.fillText(q.n, x, base); g.restore(); };
        g.lineWidth = 4; g.strokeStyle = rgba(C.black, .7); g.strokeText(q.n, x, base); g.fillStyle = q === p.hp && low(s) ? 'rgb(236,190,180)' : 'rgb(150,142,126)'; g.fillText(q.n, x, base);
        if (q.was > q.v) layer(q.v, q.was, rgba(C.paper)); layer(0, q.v, rgba(q.c));
        if (q.on) { const w = g.measureText(q.n).width; g.fillStyle = rgba(C.black, .5); g.fillRect(x - w / 2 - 1, base + 6, w + 2, 5); g.fillStyle = rgba(q.c); g.fillRect(x - w / 2, base + 7, w, 3); }
      }
      return { run: [at.x, base - 11], pray: [at.x + 82, base - 21] };
    },
  },
  {
    id: 'alcove', name: 'Alcove', from: 'Glossary: one thing, given room. The middle shows whatever needs you most, and empties when nothing does',
    draw(g, s, at) {
      const p = parts(s), y = at.y - 36, need = [[p.hp, (1 - p.hp.v) * 1.6 + (s.age < 2 ? 1 : 0), 'heart'], [p.pray, 1 - p.pray.v, 'star'], [p.run, (1 - p.run.v) * .6, 'boot']].sort((a, b) => b[1] - a[1]), [q, n, ic] = need[0];
      const calm = n < .08, w = calm ? 34 : 96, h = calm ? 34 : 66;
      g.fillStyle = rgba(C.black, .62); g.fillRect(at.x - w / 2, y - h / 2, w, h); g.lineWidth = 1; g.strokeStyle = rgba(C.paper, .45); g.strokeRect(at.x - w / 2 + .5, y - h / 2 + .5, w - 1, h - 1);
      if (calm) icon.heart(g, at.x, y, 7, rgba(C.red, .8));
      else {
        if (q.was > q.v) { g.fillStyle = rgba(C.paper, .75); g.fillRect(at.x - w / 2 + 3, y + h / 2 - 3 - (h - 6) * q.was, w - 6, (h - 6) * q.was); }
        g.fillStyle = rgba(q.c, .85); g.fillRect(at.x - w / 2 + 3, y + h / 2 - 3 - (h - 6) * q.v, w - 6, (h - 6) * q.v);
        icon[ic](g, at.x - 26, y, 10, rgba(C.black, .6)); icon[ic](g, at.x - 27, y - 1, 10, '#fff3d0'); text(g, q.n, at.x + 15, y, '#fff8e6', 32);
      }
      for (const [k, x, i] of [[p.run, at.x - 82, 'boot'], [p.pray, at.x + 82, 'star']]) {
        g.fillStyle = rgba(C.black, .55); g.fillRect(x - 24, y - 17, 48, 34); icon[i](g, x - 12, y - 3, 7, rgba(k.on ? k.c : C.paper, k.on ? 1 : .6)); text(g, k.n, x + 8, y - 3);
        g.fillStyle = rgba(k.c, .25); g.fillRect(x - 20, y + 9, 40, 3); g.fillStyle = rgba(k.c); g.fillRect(x - 20, y + 9, 40 * k.v, 3); if (k.on) { g.strokeStyle = rgba(k.c); g.lineWidth = 1.5; g.strokeRect(x - 23.5, y - 16.5, 47, 33); }
      }
      return { run: [at.x - 82, y], pray: [at.x + 82, y] };
    },
  },
  {
    id: 'eyelids', name: 'Eyelids', from: 'Glossary: borrowed scenery. You are looking through eyes: they close as you weaken, and blink on a hit', view: true,
    draw(g, s, at) {
      const p = parts(s), { w, h } = at.view, blink = !still.matches && s.age < .32 ? Math.sin(s.age / .32 * Math.PI) * .16 : 0, tired = Math.max(0, (.6 - p.hp.v) / .6) ** 1.3 * .2, c = tired + blink;
      if (c > 0) for (const [z, a] of [[1.28, .3], [1.12, .5], [1, .95]]) for (const top of [true, false]) {
        const d = h * c * z, y = top ? 0 : h, k = top ? 1 : -1; g.beginPath(); g.moveTo(0, y); g.lineTo(0, y + k * d * 2.1); g.quadraticCurveTo(w / 2, y - k * d * .1, w, y + k * d * 2.1); g.lineTo(w, y); g.closePath(); g.fillStyle = `rgba(${low(s) ? '34,8,7' : '12,9,8'},${a})`; g.fill();
      }
      if (p.pray.on) for (const x of [0, w]) { const l = g.createRadialGradient(x, h * .5, 0, x, h * .5, w * .16); l.addColorStop(0, rgba(C.teal, .4)); l.addColorStop(1, rgba(C.teal, 0)); g.fillStyle = l; g.fillRect(0, 0, w, h); }
      const y = at.y - 18; g.fillStyle = rgba(C.black, .5); g.beginPath(); g.roundRect(at.x - 104, y - 13, 208, 26, 13); g.fill();
      for (const [q, x, i] of [[p.hp, at.x - 70, 'heart'], [p.run, at.x, 'boot'], [p.pray, at.x + 70, 'star']]) { const on = q === p.hp || q.on; icon[i](g, x - 12, y, 7, rgba(on ? q.c : C.paper, on ? 1 : .55)); text(g, q.n, x + 9, y, q === p.hp ? lowText(s) : rgba(C.paper)); }
      return { run: [at.x, y], pray: [at.x + 70, y] };
    },
  },
  {
    id: 'diablo', name: 'Diablo', from: 'Your CreatureUI pictures: two great orbs with the run energy between them. The right one stands beside the inventory, because the game has the corner', alive: true, wide: true,
    draw(g, s, at) {
      const p = parts(s), r = 62, y = at.y - r - 4, L = r + 22, R = at.view.w - 236 - r - 14, mid = (L + R) / 2, bar = y + r - 22;
      const iron = g.createLinearGradient(0, bar - 12, 0, bar + 12); iron.addColorStop(0, '#5d564b'); iron.addColorStop(.5, '#37322a'); iron.addColorStop(1, '#1d1a15');
      g.fillStyle = '#0d0b08'; g.fillRect(L, bar - 13, R - L, 26); g.fillStyle = iron; g.fillRect(L, bar - 11, R - L, 22);
      const from = L + r + 20, wide = R - r - 20 - from; g.fillStyle = '#0d0b08'; g.fillRect(from - 2, bar - 6, wide + 4, 12);
      g.fillStyle = rgba(p.run.c, p.run.on ? .95 : .45); g.fillRect(from, bar - 4, wide * p.run.v, 8); g.fillStyle = 'rgba(255,255,255,.25)'; g.fillRect(from, bar - 4, wide * p.run.v, 2);
      g.fillStyle = '#0d0b08'; for (let i = 1; i < 10; i++) g.fillRect(from + wide * i / 10 - 1, bar - 6, 2, 12);
      poly(g, [[mid - 42, bar], [mid - 30, bar - 17], [mid + 30, bar - 17], [mid + 42, bar], [mid + 30, bar + 17], [mid - 30, bar + 17]], '#0d0b08');
      poly(g, [[mid - 39, bar], [mid - 28, bar - 15], [mid + 28, bar - 15], [mid + 39, bar], [mid + 28, bar + 15], [mid - 28, bar + 15]], iron);
      icon.boot(g, mid - 15, bar, 7, p.run.on ? rgba(p.run.c) : rgba(C.paper, .55)); text(g, p.run.n, mid + 11, bar, rgba(C.paper));
      for (const [q, x] of [[p.hp, L], [p.pray, R]]) {
        const rim = g.createLinearGradient(x - r, y - r, x + r, y + r); rim.addColorStop(0, '#7d7466'); rim.addColorStop(.45, '#3a352d'); rim.addColorStop(1, '#5a5347');
        disc(g, x, y, r + 11, '#0d0b08'); disc(g, x, y, r + 9, rim); disc(g, x, y, r + 2, '#0d0b08');
        for (const a of [35, 90, 145, 215, 270, 325]) { const c = Math.cos(a * Math.PI / 180), d = Math.sin(a * Math.PI / 180), e = (k, z) => [x + k * c - z * d, y + k * d + z * c]; poly(g, [e(r + 13, -9), e(r + 13, 9), e(r - 7, 0)], '#0d0b08'); poly(g, [e(r + 11, -6), e(r + 11, 6), e(r - 3, 0)], '#6b6357'); }
        g.save(); g.beginPath(); g.arc(x, y, r, 0, T); g.clip(); disc(g, x, y, r, '#14110e');
        const top = v => y + r - 2 * r * v, tilt = s.tilt * r * .5;
        const fill = (v, c) => { if (v <= 0) return; g.beginPath(); g.moveTo(x - r, top(v) - tilt); g.quadraticCurveTo(x, top(v) + Math.sin(s.t * 2 + x) * 2, x + r, top(v) + tilt); g.lineTo(x + r, y + r + 40); g.lineTo(x - r, y + r + 40); g.closePath(); g.fillStyle = c; g.fill(); };
        const deep = g.createRadialGradient(x - r * .2, y - r * .1, r * .1, x, y, r); deep.addColorStop(0, rgba(mix(q.c, [255, 255, 255], q.on ? .4 : .12))); deep.addColorStop(.55, rgba(mix(q.c, [0, 0, 0], q.on ? 0 : .18))); deep.addColorStop(1, rgba(mix(q.c, [0, 0, 0], .72)));
        if (q.was > q.v) fill(q.was, rgba(C.paper, .75)); fill(q.v, deep);
        const shine = g.createRadialGradient(x + r * .3, y - r * .48, 0, x + r * .3, y - r * .48, r * .42); shine.addColorStop(0, 'rgba(255,255,255,.6)'); shine.addColorStop(.25, 'rgba(255,255,255,.18)'); shine.addColorStop(1, 'rgba(255,255,255,0)'); disc(g, x, y, r, shine); g.restore();
        if (q.on) ring(g, x, y, r + 1, 2.5, rgba(mix(q.c, [255, 255, 255], .35)));
        if (q === p.hp && low(s)) ring(g, x, y, r + 1, 3, '#ff6a5a');
        text(g, q.n, x, y + 2, '#fff3d0', 32);
      }
      return { run: [mid, bar], pray: [R, y] };
    },
  },
];
looks.push(...second);

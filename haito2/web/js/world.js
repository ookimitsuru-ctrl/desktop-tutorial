// world.js — 地上・街・ダンジョンのマップ生成と地形描画
'use strict';
(function () {
  const T = H.T;
  const W = H.World = {};
  const SOLID = 1, WATER = 2;

  function newMap(kind, id, w, h, theme) {
    return {
      kind, id, w, h, theme,
      ground: new Array(w * h).fill(null),
      solid: new Uint8Array(w * h),
      wall: new Uint8Array(w * h),
      special: new Uint8Array(w * h), // 1:雷床 2:深水 3:砂流(右) 4:砂流(左) 5:凍結床 6:浅水
      objs: [], lights: [], entries: {}, zones: [], exits: [],
      vision: 99, dark: 0, desat: 1,
    };
  }
  W.idx = (m, x, y) => y * m.w + x;
  W.inb = (m, x, y) => x >= 0 && y >= 0 && x < m.w && y < m.h;
  W.solidAt = function (m, tx, ty) {
    if (!W.inb(m, tx, ty)) return 1;
    return m.solid[ty * m.w + tx];
  };
  W.blockedPx = function (m, px, py, fly) {
    const s = W.solidAt(m, Math.floor(px / T), Math.floor(py / T));
    if (s === WATER) return !fly;
    return s !== 0;
  };
  W.specialAt = (m, px, py) => { const tx = Math.floor(px / T), ty = Math.floor(py / T); return W.inb(m, tx, ty) ? m.special[ty * m.w + tx] : 0; };

  function stamp(m, tx, ty, w, h, v) {
    for (let y = ty; y < ty + h; y++) for (let x = tx; x < tx + w; x++) if (W.inb(m, x, y)) m.solid[y * m.w + x] = v === undefined ? SOLID : v;
  }
  function addObj(m, o) { m.objs.push(o); return o; }

  // 指定の大きさの空き地を探す（到達可能セル集合から）
  function flood(m, sx, sy) {
    const seen = new Uint8Array(m.w * m.h);
    const q = [[sx, sy]]; seen[sy * m.w + sx] = 1; const out = [];
    while (q.length) {
      const [x, y] = q.pop(); out.push([x, y]);
      for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
        const nx = x + dx, ny = y + dy;
        if (!W.inb(m, nx, ny)) continue;
        const k = ny * m.w + nx;
        if (seen[k] || m.solid[k]) continue;
        seen[k] = 1; q.push([nx, ny]);
      }
    }
    return { cells: out, seen };
  }
  W.flood = flood;

  function carve(m, x0, y0, x1, y1, r, rng, pathTile) {
    let x = x0, y = y0, n = 0;
    while ((Math.abs(x - x1) > 0 || Math.abs(y - y1) > 0) && n++ < 2000) {
      if (rng() < 0.6) x += Math.sign(x1 - x); else y += Math.sign(y1 - y);
      if (rng() < 0.15) y += rng() < 0.5 ? 1 : -1;
      x = H.clamp(x, 1, m.w - 2); y = H.clamp(y, 1, m.h - 2);
      for (let dy = -r; dy <= r; dy++) for (let dx = -r; dx <= r; dx++) {
        const ax = x + dx, ay = y + dy;
        if (!W.inb(m, ax, ay) || ax < 1 || ay < 1 || ax > m.w - 2 || ay > m.h - 2) continue;
        const k = ay * m.w + ax;
        m.solid[k] = 0;
        if (pathTile && Math.abs(dx) + Math.abs(dy) <= r - (rng() < 0.5 ? 1 : 0)) m.ground[k] = pathTile;
      }
    }
  }
  function clearObjsOnSolid0(m) {
    // 置物で塞いでいたセルが掘られたら置物を消す
    m.objs = m.objs.filter(o => !(o.deco && m.solid[o.ty * m.w + o.tx] === 0));
  }

  // ---- 地上 -------------------------------------------------------------------
  W.buildField = function (rid) {
    const R = H.D.regions.list[rid], F = H.D.regions.field;
    const th = R.theme;
    const m = newMap('field', rid, F.w, F.h, th);
    m.region = rid; m.name = R.name;
    const rng = H.mulberry(R.seed);
    const order = H.D.regions.order, ri = order.indexOf(rid);
    // 地面
    const noiseA = valueNoise(rng, m.w, m.h, 7), noiseB = valueNoise(rng, m.w, m.h, 4);
    for (let y = 0; y < m.h; y++) for (let x = 0; x < m.w; x++) {
      const k = y * m.w + x, r = rng();
      m.ground[k] = th + (r < 0.07 ? '_d' + Math.floor(rng() * 4) : '_g' + Math.floor(rng() * 4));
    }
    // 水辺・溶岩
    for (let y = 2; y < m.h - 2; y++) for (let x = 14; x < m.w - 4; x++) {
      const k = y * m.w + x;
      if (noiseA[k] > 0.74) { m.ground[k] = th + '_w'; m.solid[k] = WATER; }
    }
    // 外周の壁
    for (let x = 0; x < m.w; x++) for (const y of [0, 1, m.h - 1, m.h - 2]) treeAt(m, x, y, th, rng, true);
    for (let y = 0; y < m.h; y++) for (const x of [0, 1, m.w - 1, m.w - 2]) treeAt(m, x, y, th, rng, true);
    // 林・岩
    for (let y = 2; y < m.h - 2; y++) for (let x = 2; x < m.w - 2; x++) {
      const k = y * m.w + x;
      if (m.solid[k]) continue;
      const v = noiseB[k];
      if (v > 0.68 && rng() < 0.75) treeAt(m, x, y, th, rng);
      else if (rng() < 0.012) rockAt(m, x, y, th, rng);
      else if (rng() < 0.02) addObj(m, { type: 'deco', spr: th + '_bush', x: x * T + 8, y: y * T + 14, deco: true, tx: x, ty: y, grass: true });
    }
    // 主要地点
    const midY = Math.floor(m.h / 2);
    const gate = { x: 6, y: midY };
    const lh = { x: Math.floor(m.w * 0.48), y: 6 };
    const dn = { x: m.w - 12, y: Math.floor(m.h * 0.3) };
    const westX = 1, eastX = m.w - 2;
    const pathT = th + '_path';
    carve(m, gate.x, gate.y, dn.x, dn.y + 2, 1, rng, pathT);
    carve(m, gate.x + 10, gate.y, lh.x, lh.y + 4, 1, rng, pathT);
    if (ri > 0) carve(m, westX, midY, gate.x, gate.y, 1, rng, pathT);
    if (ri < order.length - 1) carve(m, dn.x, dn.y + 2, eastX, midY + 6, 1, rng, pathT);
    // 開けた場所
    clearRect(m, gate.x - 3, gate.y - 3, 7, 7);
    clearRect(m, lh.x - 3, lh.y - 2, 7, 7);
    clearRect(m, dn.x - 3, dn.y - 2, 7, 6);
    clearObjsOnSolid0(m);
    // 出口
    if (ri > 0) { clearRect(m, 0, midY - 1, 3, 3); m.exits.push({ x0: 0, y0: midY - 1, x1: 0, y1: midY + 1, to: order[ri - 1], entry: 'east' }); }
    if (ri < order.length - 1) { clearRect(m, m.w - 3, midY + 5, 3, 3); m.exits.push({ x0: m.w - 1, y0: midY + 5, x1: m.w - 1, y1: midY + 7, to: order[ri + 1], entry: 'west' }); }
    clearObjsOnSolid0(m);
    m.entries.west = { x: 3 * T, y: midY * T + 8 };
    m.entries.east = { x: (m.w - 4) * T, y: (midY + 6) * T + 8 };
    // 街の門
    const town = H.D.towns.list[R.town];
    addObj(m, { type: 'towngate', spr: 'house_' + town.roof, x: gate.x * T + 8, y: gate.y * T - 2, town: R.town, name: town.name, solidBox: [gate.x - 1, gate.y - 2, 3, 2] });
    stamp(m, gate.x - 1, gate.y - 2, 3, 1);
    m.entries.town = { x: gate.x * T + 8, y: (gate.y + 1) * T + 8 };
    m.lights.push({ x: gate.x * T + 8, y: gate.y * T - 10, r: 60, col: 'rgba(255,190,100,', night: true });
    // 灯台
    addObj(m, { type: 'lighthouse', spr: 'lighthouse_off', x: lh.x * T + 8, y: lh.y * T + 8, region: rid });
    stamp(m, lh.x - 1, lh.y - 1, 3, 2);
    m.entries.lighthouse = { x: lh.x * T + 8, y: (lh.y + 2) * T + 8 };
    // ダンジョン入口
    const D = H.D.dungeons.list[R.dungeon];
    addObj(m, { type: 'entrance', spr: 'entrance_' + th, x: dn.x * T + 8, y: dn.y * T + 8, dungeon: R.dungeon, name: D.name });
    stamp(m, dn.x - 1, dn.y - 1, 3, 2);
    m.entries.dungeon = { x: dn.x * T + 8, y: (dn.y + 2) * T + 4 };
    // 到達可能セル
    const fl = flood(m, gate.x, gate.y + 1);
    const cells = fl.cells.filter(([x, y]) => Math.abs(x - gate.x) > 4 || Math.abs(y - gate.y) > 4);
    const take = (minX) => {
      for (let n = 0; n < 200; n++) {
        const c = cells[Math.floor(rng() * cells.length)];
        if (c[0] < (minX || 0)) continue;
        if (m.objs.some(o => o.tx0 !== undefined && Math.abs(o.tx0 - c[0]) < 3 && Math.abs(o.ty0 - c[1]) < 3)) continue;
        return c;
      }
      return cells[Math.floor(rng() * cells.length)];
    };
    // 祠
    for (let i = 0; i < F.shrines; i++) {
      const [x, y] = take(10);
      addObj(m, { type: 'shrine', spr: 'shrine', x: x * T + 8, y: y * T + 12, key: rid + '_s' + i, tx0: x, ty0: y });
      stamp(m, x, y, 1, 1);
    }
    // 宝箱
    for (let i = 0; i < F.chests; i++) {
      const [x, y] = take(8);
      addObj(m, { type: 'chest', spr: 'chest', x: x * T + 8, y: y * T + 13, key: rid + '_c' + i, lv: zoneLv(R, x / m.w), tx0: x, ty0: y });
      stamp(m, x, y, 1, 1);
    }
    // 隠し洞窟（ふさがれた岩壁）
    {
      const [x, y] = take(20);
      addObj(m, { type: 'boulder', spr: 'boulder', x: x * T + 8, y: y * T + 14, key: rid + '_cave', tx0: x, ty0: y, lv: R.lv[1] });
      stamp(m, x, y, 1, 1);
    }
    // 雷槍の台座（灰都）
    if (rid === 'ash') {
      for (let i = 0; i < 3; i++) { const [x, y] = take(20); addObj(m, { type: 'pedestal', spr: 'pedestal_off', x: x * T + 8, y: y * T + 14, key: 'ped' + i, tx0: x, ty0: y }); stamp(m, x, y, 1, 1); }
    }
    // ゾーン（入口→奥で Lv が上がる）
    const zw = Math.floor((m.w - 10) / F.zones);
    for (let z = 0; z < F.zones; z++) {
      const x0 = 10 + z * zw, x1 = x0 + zw;
      const zc = cells.filter(([x, y]) => x >= x0 && x < x1);
      const span = (R.lv[1] + 3 - R.lv[0]) / F.zones;
      m.zones.push({ x0, x1, cells: zc, lv: [Math.round(R.lv[0] + span * z), Math.round(R.lv[0] + span * (z + 1))], max: F.maxPerZone });
    }
    // 徘徊中ボスの巡回路
    m.patrol = [];
    for (let i = 0; i < 4; i++) { const c = take(24); m.patrol.push({ x: c[0] * T + 8, y: c[1] * T + 8 }); }
    m.reachable = fl.seen;
    m.bgm = R.bgm;
    prerender(m);
    return m;
  };
  function zoneLv(R, t) { return Math.round(H.lerp(R.lv[0], R.lv[1] + 2, t)); }
  function clearRect(m, x0, y0, w, h) {
    for (let y = y0; y < y0 + h; y++) for (let x = x0; x < x0 + w; x++) if (W.inb(m, x, y)) {
      const k = y * m.w + x;
      m.solid[k] = 0;
      if (m.ground[k] && m.ground[k].endsWith('_w')) m.ground[k] = m.theme + '_g0';
    }
    m.objs = m.objs.filter(o => !(o.deco && o.tx >= x0 && o.tx < x0 + w && o.ty >= y0 && o.ty < y0 + h));
  }
  function treeAt(m, x, y, th, rng, edge) {
    const k = y * m.w + x;
    m.solid[k] = SOLID;
    if (m.ground[k] && m.ground[k].endsWith('_w')) m.ground[k] = th + '_g0';
    if (edge && (x + y) % 2 === 1 && rng() < 0.4) return addObj(m, { type: 'deco', spr: th + '_bush', x: x * T + 8, y: y * T + 14, deco: true, tx: x, ty: y });
    addObj(m, { type: 'deco', spr: th + (rng() < 0.5 ? '_tree' : '_tree2'), x: x * T + 8 + (edge ? 0 : Math.floor(rng() * 5) - 2), y: y * T + 14, deco: true, tx: x, ty: y, tree: true });
  }
  function rockAt(m, x, y, th, rng) {
    const k = y * m.w + x; m.solid[k] = SOLID;
    addObj(m, { type: 'deco', spr: th + '_rock', x: x * T + 8, y: y * T + 15, deco: true, tx: x, ty: y });
  }
  function valueNoise(rng, w, h, sc) {
    const gw = Math.ceil(w / sc) + 2, gh = Math.ceil(h / sc) + 2, g = [];
    for (let i = 0; i < gw * gh; i++) g.push(rng());
    const out = new Float32Array(w * h);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
      const fx = x / sc, fy = y / sc, ix = Math.floor(fx), iy = Math.floor(fy);
      let tx = fx - ix, ty = fy - iy; tx = tx * tx * (3 - 2 * tx); ty = ty * ty * (3 - 2 * ty);
      const a = g[iy * gw + ix] * (1 - tx) + g[iy * gw + ix + 1] * tx;
      const b = g[(iy + 1) * gw + ix] * (1 - tx) + g[(iy + 1) * gw + ix + 1] * tx;
      out[y * w + x] = a * (1 - ty) + b * ty;
    }
    return out;
  }

  // ---- 街 ---------------------------------------------------------------------
  const FAC_NAMES = { shop: '道具屋', inn: '宿', church: '教会', smith: '鍛冶屋', library: '魔法書庫', appraise: '鑑定所', arena: '闘技場', board: '依頼掲示板' };
  W.FAC_NAMES = FAC_NAMES;
  W.buildTown = function (tid) {
    const t = H.D.towns.list[tid];
    const reg = H.D.regions.list[t.region];
    const small = tid === 'hut';
    const mw = small ? 26 : 40, mh = small ? 18 : 26;
    const m = newMap('town', tid, mw, mh, reg.theme);
    m.name = t.name; m.town = tid; m.region = t.region;
    const rng = H.mulberry(tid.length * 977 + 13);
    const roof = t.roof;
    for (let y = 0; y < mh; y++) for (let x = 0; x < mw; x++) {
      m.ground[y * mw + x] = reg.theme + '_g' + Math.floor(rng() * 4);
    }
    // 石畳の広場と通り
    const px0 = 4, py0 = small ? 9 : 12, pw = mw - 8, ph = small ? 5 : 7;
    for (let y = py0; y < py0 + ph; y++) for (let x = px0; x < px0 + pw; x++) m.ground[y * mw + x] = 'town_' + roof + '_c' + (rng() < 0.5 ? 0 : 1);
    for (let y = py0 + ph; y < mh; y++) for (let x = Math.floor(mw / 2) - 1; x <= Math.floor(mw / 2) + 1; x++) m.ground[y * mw + x] = 'town_' + roof + '_c0';
    // 外周
    for (let x = 0; x < mw; x++) { treeAt(m, x, 0, reg.theme, rng, true); treeAt(m, x, 1, reg.theme, rng, true); if (Math.abs(x - mw / 2) > 2) { treeAt(m, x, mh - 1, reg.theme, rng, true); } }
    for (let y = 0; y < mh; y++) { treeAt(m, 0, y, reg.theme, rng, true); treeAt(m, mw - 1, y, reg.theme, rng, true); }
    // 施設の建物（上段に並べる）
    const facs = t.facilities;
    const slotW = Math.floor((mw - 4) / Math.max(1, facs.length));
    facs.forEach((f, i) => {
      const cx = 2 + slotW * i + Math.floor(slotW / 2);
      const by = small ? 7 : 9;
      const isChurch = f === 'church';
      const spr = f === 'board' ? 'board' : f === 'arena' ? 'stall_' + roof : (isChurch ? 'church_' : 'house_') + roof;
      const info = H.sprInfo(spr);
      addObj(m, { type: 'building', spr, x: cx * T + 8, y: by * T + 2, fac: f });
      const bw = Math.ceil(info[2] / T);
      stamp(m, cx - Math.floor(bw / 2), by - 1, bw, 2);
      const npc = t.npcs[f];
      if (npc && f !== 'board') addObj(m, { type: 'npc', spr: npc.spr, x: cx * T + 8, y: (by + 2) * T, fac: f, name: npc.name, label: FAC_NAMES[f] });
      if (f === 'board') addObj(m, { type: 'npc', spr: null, x: cx * T + 8, y: (by + 1) * T + 4, fac: f, name: '依頼掲示板', label: FAC_NAMES[f], invisible: true });
      m.lights.push({ x: cx * T + 8, y: by * T - 6, r: 44, col: 'rgba(255,200,120,', night: true });
    });
    // 噴水
    if (!small) {
      addObj(m, { type: 'deco', spr: 'fountain', x: Math.floor(mw / 2) * T + 8, y: (py0 + 4) * T, anim: 3 });
      stamp(m, Math.floor(mw / 2) - 1, py0 + 3, 3, 1);
    } else {
      addObj(m, { type: 'deco', spr: 'campfire', x: Math.floor(mw / 2) * T + 8, y: (py0 + 3) * T, anim: 2 });
      stamp(m, Math.floor(mw / 2), py0 + 2, 1, 1);
      m.lights.push({ x: Math.floor(mw / 2) * T + 8, y: (py0 + 2) * T + 8, r: 70, col: 'rgba(255,170,80,', always: true });
    }
    // 住民
    (t.talk || []).forEach((tk, i) => {
      addObj(m, { type: 'npc', spr: tk.spr, x: (6 + i * 9) * T + 8, y: (py0 + ph - 1) * T + 4, talk: tk.lines, name: tk.name, wander: true });
    });
    // 出口（下）
    m.exits.push({ x0: Math.floor(mw / 2) - 2, y0: mh - 1, x1: Math.floor(mw / 2) + 2, y1: mh - 1, to: 'field:' + t.region, entry: 'town' });
    m.entries.south = { x: Math.floor(mw / 2) * T + 8, y: (mh - 3) * T };
    m.entries.church = { x: Math.floor(mw / 2) * T + 8, y: (py0 + 1) * T };
    m.bgm = 'town_' + tid;
    m.safe = true;
    prerender(m);
    return m;
  };

  // ---- ダンジョン -------------------------------------------------------------
  W.lampFloors = function (D) { const out = []; for (let f = 5; f < D.floors; f += 5) out.push(f); return out; };
  W.midFloor = function (D) { const l = W.lampFloors(D); return (l.length ? l[l.length - 1] : D.floors) - 1; };

  W.buildFloor = function (did, floor) {
    const D = H.D.dungeons.list[did], RU = H.D.dungeons.rules;
    const lamps = W.lampFloors(D);
    if (lamps.includes(floor)) return buildLamp(did, floor);
    if (floor === W.midFloor(D)) return buildArena(did, floor, 'mid');
    if (floor === D.floors) return buildAnte(did, floor);
    const rng = H.mulberry(D.seed + floor * 131);
    const m = newMap('dungeon', did + ':' + floor, RU.floorW, RU.floorH, D.theme);
    m.dungeon = did; m.floor = floor; m.name = D.name + '　' + floor + '階';
    fillWall(m);
    const nRooms = rng.int(RU.roomsMin, RU.roomsMax);
    const rooms = [];
    for (let tries = 0; rooms.length < nRooms && tries < 400; tries++) {
      const w = rng.int(7, 12), h = rng.int(6, 9);
      const x = rng.int(2, m.w - w - 3), y = rng.int(2, m.h - h - 3);
      if (rooms.some(r => x < r.x + r.w + 2 && x + w + 2 > r.x && y < r.y + r.h + 2 && y + h + 2 > r.y)) continue;
      rooms.push({ x, y, w, h, cx: x + Math.floor(w / 2), cy: y + Math.floor(h / 2) });
    }
    // 部屋を左から順に（大まかに）つなぐ
    rooms.sort((a, b) => a.cx - b.cx + (a.cy - b.cy) * 0.3);
    for (const r of rooms) digRect(m, r.x, r.y, r.w, r.h, rng);
    const corridors = [];
    for (let i = 1; i < rooms.length; i++) corridors.push(digCorr(m, rooms[i - 1], rooms[i], rng));
    for (let k = 0; k < 2 && rooms.length > 3; k++) { const a = rng.int(0, rooms.length - 3); corridors.push(digCorr(m, rooms[a], rooms[a + 2], rng)); }
    const start = rooms[0], goal = rooms[rooms.length - 1];
    // 階段
    m.entries.up = { x: start.cx * T + 8, y: (start.cy + 1) * T + 8 };
    addObj(m, { type: 'stairs_up', spr: 't_stairs_up', x: start.cx * T + 8, y: start.cy * T + 16, flat: true, tx0: start.cx, ty0: start.cy });
    addObj(m, { type: 'stairs_down', spr: 't_stairs_down', x: goal.cx * T + 8, y: goal.cy * T + 16, flat: true, tx0: goal.cx, ty0: goal.cy });
    m.entries.down = { x: goal.cx * T + 8, y: (goal.cy + 1) * T + 8 };
    // 敵の配置（部屋ごと）
    m.rooms = rooms;
    m.zones = rooms.slice(1).map(r => ({ room: r, n: rng.int(RU.mobPerRoom[0], RU.mobPerRoom[1]) }));
    // 宝箱
    const nChest = rng.int(1, 2);
    for (let i = 0; i < nChest; i++) {
      const r = rooms[rng.int(1, rooms.length - 1)];
      const x = r.x + 1 + rng.int(0, r.w - 3), y = r.y + 1;
      if (m.objs.some(o => o.tx0 === x && o.ty0 === y)) continue;
      addObj(m, { type: 'chest', spr: 'chest', x: x * T + 8, y: y * T + 13, key: did + '_' + floor + '_' + i, lv: H.lerp(D.lv[0], D.lv[1], floor / D.floors) + 1, tx0: x, ty0: y, dungeon: true });
      stamp(m, x, y, 1, 1);
    }
    // 壁の松明
    for (const r of rooms) if (rng() < 0.7) {
      const x = r.x + rng.int(1, r.w - 2), y = r.y - 1;
      if (m.wall[y * m.w + x] && !m.wall[(y + 1) * m.w + x]) { m.ground[y * m.w + x] = D.theme + '_face1'; m.lights.push({ x: x * T + 8, y: y * T + 6, r: 52, col: 'rgba(255,180,90,', flicker: true }); }
    }
    // ギミック
    applyGimmick(m, D, rooms, corridors, rng, floor);
    m.vision = (D.gimmick === 'sand' || floor % 3 === 0) ? RU.visionDark : RU.visionFloor;
    m.dark = 1;
    m.desat = Math.max(0.3, 1 - RU.desatPerFloor * floor);
    m.bgm = D.bgm;
    prerender(m);
    return m;
  };
  function fillWall(m) {
    for (let i = 0; i < m.w * m.h; i++) { m.solid[i] = SOLID; m.wall[i] = 1; }
  }
  function digRect(m, x0, y0, w, h, rng) {
    for (let y = y0; y < y0 + h; y++) for (let x = x0; x < x0 + w; x++) {
      const k = y * m.w + x; m.solid[k] = 0; m.wall[k] = 0;
      m.ground[k] = m.theme + '_f' + (rng() < 0.15 ? 2 : rng() < 0.5 ? 1 : 0);
    }
  }
  function digCorr(m, a, b, rng) {
    const pts = [];
    let x = a.cx, y = a.cy;
    const horizFirst = rng() < 0.5;
    const step = (tx, ty) => {
      while (x !== tx || y !== ty) {
        if (x !== tx) x += Math.sign(tx - x); else y += Math.sign(ty - y);
        for (let d = 0; d < 2; d++) {
          const cx = x + (x === tx && y !== ty ? d : 0), cy = y + (y === ty && x !== tx ? d : 0);
          if (!W.inb(m, cx, cy)) continue;
          const k = cy * m.w + cx;
          if (m.wall[k]) { m.wall[k] = 0; m.solid[k] = 0; m.ground[k] = m.theme + '_f2'; pts.push([cx, cy]); }
        }
      }
    };
    if (horizFirst) { step(b.cx, a.cy); step(b.cx, b.cy); } else { step(a.cx, b.cy); step(b.cx, b.cy); }
    return pts;
  }
  function applyGimmick(m, D, rooms, corridors, rng, floor) {
    const g = D.gimmick;
    const mid = rooms.slice(1, -1);
    if (g === 'roots') {
      // 通路の途中を根で塞ぐ（松明で焼く）
      corridors.slice(0, 2).forEach((c, i) => {
        if (c.length < 6) return;
        const [x, y] = c[Math.floor(c.length / 2)];
        const nb = c.filter(([a, b]) => Math.abs(a - x) + Math.abs(b - y) <= 1);
        for (const [a, b] of nb) { stamp(m, a, b, 1, 1, 3); addObj(m, { type: 'roots', spr: 'roots', x: a * T + 8, y: b * T + 16, tx0: a, ty0: b, group: 'r' + i }); }
      });
    } else if (g === 'bolts') {
      for (const r of mid) if (rng() < 0.7) {
        for (let y = r.y; y < r.y + r.h; y++) for (let x = r.x; x < r.x + r.w; x++) if ((x + y) % 3 === (floor % 3) && rng() < 0.8) m.special[y * m.w + x] = 1;
      }
      for (const c of corridors) for (const [x, y] of c) if (rng() < 0.3) m.special[y * m.w + x] = 1;
    } else if (g === 'water') {
      for (const r of mid) if (rng() < 0.6) {
        for (let y = r.y; y < r.y + r.h; y++) for (let x = r.x; x < r.x + r.w; x++) m.special[y * m.w + x] = 2;
        const vx = r.x, vy = r.y - 1;
        if (m.wall[vy * m.w + vx]) addObj(m, { type: 'valve', spr: 'valve_off', x: (r.x + 1) * T + 8, y: (r.y) * T + 14, room: r, tx0: r.x + 1, ty0: r.y });
      }
    } else if (g === 'sand') {
      for (const r of mid) if (rng() < 0.7) {
        const dir = rng() < 0.5 ? 3 : 4;
        for (let y = r.y + 1; y < r.y + r.h - 1; y++) if (y % 2 === 0) for (let x = r.x; x < r.x + r.w; x++) m.special[y * m.w + x] = dir;
      }
      m.needTorch = true;
    } else if (g === 'ice') {
      for (const r of mid) if (rng() < 0.7) for (let y = r.y; y < r.y + r.h; y++) for (let x = r.x; x < r.x + r.w; x++) m.special[y * m.w + x] = 5;
      corridors.slice(0, 2).forEach((c, i) => {
        if (c.length < 6) return;
        const [x, y] = c[Math.floor(c.length / 2)];
        const nb = c.filter(([a, b]) => Math.abs(a - x) + Math.abs(b - y) <= 1);
        for (const [a, b] of nb) { stamp(m, a, b, 1, 1, 3); addObj(m, { type: 'iceblock', spr: 'iceblock', x: a * T + 8, y: b * T + 16, tx0: a, ty0: b, group: 'i' + i }); }
      });
    } else if (g === 'ashwind') {
      m.ashwind = true;
      for (const r of rooms) {
        const x = r.cx + (rng() < 0.5 ? -2 : 2), y = r.cy;
        addObj(m, { type: 'lightpillar', spr: 'lightpillar', x: x * T + 8, y: y * T + 14, tx0: x, ty0: y });
        stamp(m, x, y, 1, 1);
        m.lights.push({ x: x * T + 8, y: y * T - 18, r: 46, col: 'rgba(255,230,140,' });
      }
    }
  }
  function buildLamp(did, floor) {
    const D = H.D.dungeons.list[did];
    const m = newMap('dungeon', did + ':' + floor, 22, 16, D.theme);
    m.dungeon = did; m.floor = floor; m.name = D.name + '　' + floor + '階　灯の間';
    fillWall(m);
    const rng = H.mulberry(D.seed + floor);
    digRect(m, 3, 3, 16, 10, rng);
    addObj(m, { type: 'spring', spr: 'spring', x: 11 * T, y: 8 * T, anim: 3 });
    stamp(m, 10, 7, 2, 1);
    addObj(m, { type: 'warp', spr: 't_warp0', x: 6 * T + 8, y: 10 * T + 16, flat: true, tx0: 6, ty0: 10 });
    addObj(m, { type: 'stairs_up', spr: 't_stairs_up', x: 4 * T + 8, y: 4 * T + 16, flat: true, tx0: 4, ty0: 4 });
    addObj(m, { type: 'stairs_down', spr: 't_stairs_down', x: 17 * T + 8, y: 4 * T + 16, flat: true, tx0: 17, ty0: 4 });
    m.entries.up = { x: 4 * T + 8, y: 6 * T };
    m.entries.down = { x: 17 * T + 8, y: 6 * T };
    m.entries.warp = { x: 6 * T + 8, y: 9 * T + 8 };
    m.lights.push({ x: 11 * T, y: 7 * T, r: 120, col: 'rgba(160,240,255,', always: true });
    m.vision = H.D.dungeons.rules.visionLamp; m.dark = 1; m.safe = true; m.lamp = true;
    m.desat = 1; m.bgm = 'lamp';
    prerender(m);
    return m;
  }
  function buildArena(did, floor, tier) {
    const D = H.D.dungeons.list[did];
    const m = newMap('dungeon', did + ':' + floor, 30, 22, D.theme);
    m.dungeon = did; m.floor = floor; m.name = D.name + '　' + floor + '階　番人の間';
    fillWall(m);
    const rng = H.mulberry(D.seed + floor * 7);
    digRect(m, 3, 3, 24, 16, rng);
    m.entries.up = { x: 15 * T + 8, y: 17 * T };
    addObj(m, { type: 'stairs_up', spr: 't_stairs_up', x: 15 * T + 8, y: 18 * T + 16, flat: true, tx0: 15, ty0: 18 });
    m.stairsDownAt = { x: 15 * T + 8, y: 4 * T + 16, tx: 15, ty: 4 };
    m.entries.down = { x: 15 * T + 8, y: 6 * T };
    m.arena = { boss: D.midboss, tier: 'mid', cx: 15 * T + 8, cy: 9 * T };
    for (const [x, y] of [[4, 2], [25, 2], [10, 2], [20, 2]]) { m.ground[y * m.w + x] = D.theme + '_face1'; m.lights.push({ x: x * T + 8, y: y * T + 6, r: 60, col: 'rgba(255,180,90,', flicker: true }); }
    m.vision = 9; m.dark = 1; m.desat = 0.85; m.bgm = D.bgm;
    prerender(m);
    return m;
  }
  function buildAnte(did, floor) {
    const D = H.D.dungeons.list[did];
    const m = newMap('dungeon', did + ':' + floor, 22, 18, D.theme);
    m.dungeon = did; m.floor = floor; m.name = D.name + '　最深部';
    fillWall(m);
    const rng = H.mulberry(D.seed + 999);
    digRect(m, 5, 4, 12, 12, rng);
    addObj(m, { type: 'bossdoor', spr: 'bossdoor', x: 11 * T, y: 4 * T + 8, solid: true });
    stamp(m, 10, 3, 2, 1);
    m.entries.up = { x: 11 * T, y: 14 * T };
    addObj(m, { type: 'stairs_up', spr: 't_stairs_up', x: 11 * T, y: 15 * T + 16, flat: true, tx0: 10, ty0: 15 });
    m.entries.door = { x: 11 * T, y: 6 * T };
    for (const [x, y] of [[6, 3], [15, 3]]) { m.ground[y * m.w + x] = D.theme + '_face1'; m.lights.push({ x: x * T + 8, y: y * T + 6, r: 60, col: 'rgba(255,160,80,', flicker: true }); }
    m.vision = 7; m.dark = 1; m.desat = 0.6; m.bgm = 'warn';
    prerender(m);
    return m;
  }
  W.buildBossRoom = function (did) {
    const D = H.D.dungeons.list[did];
    const big = did === 'depths';
    const m = newMap('boss', did + ':boss', big ? 34 : 30, big ? 24 : 22, D.theme);
    m.dungeon = did; m.floor = D.floors; m.name = D.name + '　最深部';
    fillWall(m);
    const rng = H.mulberry(D.seed + 4242);
    digRect(m, 2, 3, m.w - 4, m.h - 5, rng);
    m.entries.start = { x: (m.w / 2) * T, y: (m.h - 4) * T };
    m.arena = { boss: D.boss, tier: 'big', cx: (m.w / 2) * T, cy: 8 * T };
    for (let x = 4; x < m.w - 4; x += 6) { m.ground[2 * m.w + x] = D.theme + '_face1'; m.lights.push({ x: x * T + 8, y: 2 * T + 6, r: 64, col: 'rgba(255,170,90,', flicker: true }); }
    if (D.gimmick === 'ashwind') {
      // 灯の柱4本（第3段階で3本に減る）
      m.pillars = [];
      for (const [x, y] of [[8, 9], [m.w - 9, 9], [8, m.h - 8], [m.w - 9, m.h - 8]]) {
        const o = addObj(m, { type: 'lightpillar', spr: 'lightpillar', x: x * T + 8, y: y * T + 14, tx0: x, ty0: y });
        stamp(m, x, y, 1, 1); m.pillars.push(o);
        m.lights.push({ x: x * T + 8, y: y * T - 18, r: 56, col: 'rgba(255,230,140,', pillar: o });
      }
      m.ashwind = true;
    }
    if (D.gimmick === 'bolts') {
      for (let y = 3; y < m.h - 2; y++) for (let x = 2; x < m.w - 2; x++) if ((x * 7 + y * 3) % 5 !== 0) m.special[y * m.w + x] = 0;
    }
    m.vision = 10; m.dark = 1; m.desat = 0.8; m.bgm = did === 'depths' ? 'final' : 'boss';
    prerender(m);
    return m;
  };
  W.buildArenaPit = function () {
    const m = newMap('arena', 'arena', 26, 18, 'desert');
    const rng = H.mulberry(77);
    for (let y = 0; y < m.h; y++) for (let x = 0; x < m.w; x++) m.ground[y * m.w + x] = 'desert_g' + Math.floor(rng() * 4);
    for (let x = 0; x < m.w; x++) { m.solid[x] = 1; m.solid[(m.h - 1) * m.w + x] = 1; m.ground[x] = 'crypt_top'; m.ground[(m.h - 1) * m.w + x] = 'crypt_top'; m.ground[m.w + x] = 'crypt_face0'; m.solid[m.w + x] = 1; }
    for (let y = 0; y < m.h; y++) { m.solid[y * m.w] = 1; m.solid[y * m.w + m.w - 1] = 1; m.ground[y * m.w] = 'crypt_top'; m.ground[y * m.w + m.w - 1] = 'crypt_top'; }
    m.entries.start = { x: 13 * T, y: 13 * T };
    m.name = 'ザム＝カル闘技場'; m.bgm = 'midboss'; m.vision = 99; m.dark = 0;
    prerender(m);
    return m;
  };

  // ---- 地形の事前描画 ---------------------------------------------------------
  function prerender(m) {
    const frames = [];
    const hasAnim = m.ground.some(g => g && g.endsWith('_w')) || m.special.some(s => s === 2 || s === 6);
    const nf = hasAnim ? 2 : 1;
    for (let f = 0; f < nf; f++) {
      const c = document.createElement('canvas');
      c.width = m.w * T; c.height = m.h * T;
      const g = c.getContext('2d');
      g.imageSmoothingEnabled = false;
      for (let y = 0; y < m.h; y++) for (let x = 0; x < m.w; x++) {
        const k = y * m.w + x;
        let name = m.ground[k];
        if (m.wall[k]) {
          const below = y + 1 < m.h ? m.wall[(y + 1) * m.w + x] : 1;
          if (!name || !name.includes('_face')) name = below ? m.theme + '_top' : m.theme + '_face' + ((x * 7 + y * 3) % 5 === 0 ? 2 : 0);
          H.spr(g, name, 0, x * T, y * T);
          if (name.endsWith('_top')) { // 壁の上面は暗く沈め、縁に光を入れる
            g.fillStyle = 'rgba(8,4,14,0.55)'; g.fillRect(x * T, y * T, T, T);
            const wl = (xx, yy) => xx < 0 || yy < 0 || xx >= m.w || yy >= m.h || m.wall[yy * m.w + xx];
            g.fillStyle = 'rgba(255,230,190,0.28)';
            if (!wl(x, y - 1)) g.fillRect(x * T, y * T, T, 1);
            if (!wl(x - 1, y)) g.fillRect(x * T, y * T, 1, T);
            if (!wl(x + 1, y)) g.fillRect(x * T + T - 1, y * T, 1, T);
            if (!wl(x, y + 2) && wl(x, y + 1)) { g.fillStyle = 'rgba(0,0,0,0.3)'; g.fillRect(x * T, y * T + T - 2, T, 2); }
          }
          continue;
        }
        if (!name) continue;
        if (name.endsWith('_w')) name = name + f;
        H.spr(g, name, 0, x * T, y * T);
        const sp = m.special[k];
        if (sp === 2) H.spr(g, 't_shallow' + f, 0, x * T, y * T, false, 0.85);
        else if (sp === 5) H.spr(g, 't_icefloor', 0, x * T, y * T);
        else if (sp === 1) H.spr(g, 't_bolt0', 0, x * T, y * T);
        else if (sp === 6) H.spr(g, 't_shallow' + f, 0, x * T, y * T, false, 0.35);
      }
      // 水辺の縁取りと、壁の下の影
      for (let y = 0; y < m.h; y++) for (let x = 0; x < m.w; x++) {
        const k = y * m.w + x;
        const isW = m.ground[k] && m.ground[k].endsWith('_w');
        if (isW) {
          if (y > 0 && !(m.ground[k - m.w] || '').endsWith('_w')) { g.fillStyle = 'rgba(255,255,255,0.45)'; g.fillRect(x * T, y * T, T, 1); g.fillStyle = 'rgba(0,0,0,0.25)'; g.fillRect(x * T, y * T + 1, T, 2); }
          if (x > 0 && !(m.ground[k - 1] || '').endsWith('_w')) { g.fillStyle = 'rgba(0,0,0,0.2)'; g.fillRect(x * T, y * T, 1, T); }
          if (x < m.w - 1 && !(m.ground[k + 1] || '').endsWith('_w')) { g.fillStyle = 'rgba(255,255,255,0.18)'; g.fillRect(x * T + T - 1, y * T, 1, T); }
        }
        if (!m.wall[k] && y > 0 && m.wall[k - m.w]) { g.fillStyle = 'rgba(0,0,0,0.35)'; g.fillRect(x * T, y * T, T, 4); g.fillStyle = 'rgba(0,0,0,0.18)'; g.fillRect(x * T, y * T + 4, T, 3); }
        if (!m.wall[k] && x > 0 && m.wall[k - 1]) { g.fillStyle = 'rgba(0,0,0,0.2)'; g.fillRect(x * T, y * T, 3, T); }
      }
      frames.push(c);
    }
    m.canvas = frames;
  }
  W.prerender = prerender;
  // 地形を一部描き直す（根が焼けた、弁で排水した等）
  W.redrawTile = function (m, x, y) {
    for (let f = 0; f < m.canvas.length; f++) {
      const g = m.canvas[f].getContext('2d');
      const k = y * m.w + x;
      let name = m.ground[k] || (m.theme + '_f0');
      if (name.endsWith('_w')) name += f;
      H.spr(g, name, 0, x * T, y * T);
      const sp = m.special[k];
      if (sp === 2) H.spr(g, 't_shallow' + f, 0, x * T, y * T, false, 0.85);
      else if (sp === 6) H.spr(g, 't_shallow' + f, 0, x * T, y * T, false, 0.35);
      else if (sp === 5) H.spr(g, 't_icefloor', 0, x * T, y * T);
      else if (sp === 1) H.spr(g, 't_bolt0', 0, x * T, y * T);
    }
  };
})();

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
    if (ri > 0) { clearRect(m, 0, midY - 1, 6, 3); m.exits.push({ x0: 0, y0: midY - 1, x1: 0, y1: midY + 1, to: order[ri - 1], entry: 'east' }); }
    if (ri < order.length - 1) { clearRect(m, m.w - 7, midY + 5, 7, 3); m.exits.push({ x0: m.w - 1, y0: midY + 5, x1: m.w - 1, y1: midY + 7, to: order[ri + 1], entry: 'west' }); }
    clearObjsOnSolid0(m);
    // 入口はタイルの中心に置く（隣の水や木に体が食い込まないように）
    m.entries.west = { x: 3 * T + 8, y: midY * T + 8 };
    m.entries.east = { x: (m.w - 4) * T + 8, y: (midY + 6) * T + 8 };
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
  // 意味のない世間話
  const CHATTER = [
    ['今日の晩ごはん、何にしようかしら。', 'また豆のスープかしらね。'],
    ['うちの猫、また屋根の上で寝てるんだ。', '降りてこないんだよなあ。'],
    ['井戸の水が、今日はちょっと冷たい気がする。'],
    ['昨日、変な形の雲を見たよ。', '……パンに似てた。'],
    ['あー、肩がこる。', '年かねえ。'],
    ['ねえねえ、旅の人？', '背中の荷物、重そうだね！'],
    ['この石畳、ぼくのじいちゃんが敷いたんだって。', 'ほんとかどうかは知らない。'],
    ['洗濯物が乾かないのよ。', '灰が降るとすぐ汚れるし……'],
    ['鼻歌が止まらないんだ。', 'ふんふふーん♪'],
    ['宿の女将さんのシチューは絶品だよ。'],
    ['朝はやっぱり焼きたてのパンだね。'],
    ['見張りって、退屈なんだよなあ。', '……今のは内緒だぞ。'],
    ['右足から歩くと、いいことがある気がするの。'],
    ['くしゃみが出そうで出ない。', '……はっ……出ない。'],
    ['こないだ道で銅貨を拾ったんだ。', 'ちょっといい日だった。'],
    ['猫って、なんであんなに狭いところが好きなんだろう。'],
    ['ここだけの話、あの角のパン屋……', 'いや、やっぱりなんでもない。'],
    ['にんじんは嫌い！', 'でもお母さんには内緒ね。'],
    ['空が広いねえ。', '……それだけ。'],
    ['今年のかぼちゃは大きく育ったよ。'],
  ];
  const CHAT_SPR = ['villager', 'villager2', 'oldman', 'oldwoman', 'guard', 'farmer', 'girl', 'boy', 'maid'];
  const CHAT_NAME = { villager: '町の人', villager2: '町娘', oldman: 'おじいさん', oldwoman: 'おばあさん', guard: '見張り', farmer: '農夫', girl: '女の子', boy: '男の子', maid: 'お手伝いさん' };
  const CATS = ['grey', 'orange', 'black', 'white'];
  W.CHATTER = CHATTER;

  function addChatter(m, rng, x, y, area) {
    const s = CHAT_SPR[Math.floor(rng() * CHAT_SPR.length)];
    const lines = CHATTER[Math.floor(rng() * CHATTER.length)];
    return addObj(m, { type: 'npc', spr: 'npc_' + s, walk: s, x, y, talk: lines, name: CHAT_NAME[s], wander: true, area, hx: x, hy: y });
  }
  function addCat(m, rng, x, y, area) {
    const c = CATS[Math.floor(rng() * CATS.length)];
    return addObj(m, { type: 'cat', cat: c, spr: 'cat_' + c + '_sit', x, y, area, mode: 'sit', modeT: 1 + rng() * 4, face: rng() < 0.5 ? 1 : -1 });
  }

  // 建物を置く（lx: 中心タイル, dr: 扉の段）。enter: 中に入れる鍵
  function placeBuilding(m, spr, lx, dr, enter, tid) {
    const info = H.sprInfo(spr);
    const w = info[2], h = info[3];
    addObj(m, { type: 'building', spr, x: lx * T + 8, y: (dr + 1) * T, fac: enter });
    const a = Math.floor((lx * T + 8 - w / 2 + 6) / T), b = Math.floor((lx * T + 8 + w / 2 - 7) / T);
    const rows = Math.ceil((h - 6) / T);
    for (let y = dr - rows + 1; y <= dr; y++) for (let x = a; x <= b; x++) if (W.inb(m, x, y)) { m.solid[y * m.w + x] = SOLID; m.ground[y * m.w + x] = m.ground[y * m.w + x] || null; }
    if (enter) {
      m.solid[dr * m.w + lx] = 0;
      m.exits.push({ x0: lx, y0: dr, x1: lx, y1: dr, to: 'interior:' + tid + ':' + enter, entry: 'door' });
      addObj(m, { type: 'door', x: lx * T + 8, y: (dr + 1) * T - 4, to: tid + ':' + enter, label: '入る' });
      m.entries['door_' + enter] = { x: lx * T + 8, y: (dr + 1) * T + 14 };
    }
    return { a, b };
  }
  function decoAt(m, spr, tx, ty, opt) {
    opt = opt || {};
    const k = ty * m.w + tx;
    if (!W.inb(m, tx, ty) || m.solid[k] || m.used[k]) return null;
    if (opt.solid !== false) m.solid[k] = SOLID;
    m.used[k] = 1;
    return addObj(m, Object.assign({ type: 'deco', spr, x: tx * T + 8, y: ty * T + 14, tx, ty, deco: true }, opt.o || {}));
  }

  W.buildTown = function (tid) {
    const t = H.D.towns.list[tid];
    const reg = H.D.regions.list[t.region];
    const small = tid === 'hut';
    const L = small ? {
      mw: 30, mh: 22, ns: [13, 15], ew: [[9, 10], [18, 19]], plaza: [9, 11, 19, 16], center: [14, 13],
      lots: [[10, 8], [18, 8], [5, 8], [23, 8], [5, 17], [23, 17]],
    } : {
      mw: 48, mh: 34, ns: [23, 25], ew: [[9, 10], [20, 21], [29, 30]], plaza: [17, 11, 30, 19], center: [24, 15],
      lots: [[17, 8], [31, 8], [11, 19], [37, 19], [11, 8], [37, 8], [5, 19], [43, 19], [5, 8], [43, 8], [5, 28], [11, 28], [17, 28], [31, 28], [37, 28], [43, 28]],
    };
    const mw = L.mw, mh = L.mh;
    const m = newMap('town', tid, mw, mh, reg.theme);
    m.used = new Uint8Array(mw * mh);
    m.name = t.name; m.town = tid; m.region = t.region;
    const rng = H.mulberry(tid.length * 977 + 13);
    const roof = t.roof;
    const street = new Uint8Array(mw * mh);
    for (let y = 0; y < mh; y++) for (let x = 0; x < mw; x++) m.ground[y * mw + x] = reg.theme + '_g' + Math.floor(rng() * 4);
    const cob = (x, y, v) => { if (!W.inb(m, x, y)) return; m.ground[y * mw + x] = 'town_' + roof + '_c' + v; street[y * mw + x] = 1; };
    // 通り
    for (const [y0, y1] of L.ew) for (let y = y0; y <= y1; y++) for (let x = 2; x < mw - 2; x++) cob(x, y, rng() < 0.85 ? 0 : 1);
    for (let y = L.ew[0][0]; y < mh; y++) for (let x = L.ns[0]; x <= L.ns[1]; x++) cob(x, y, rng() < 0.85 ? 0 : 1);
    // 広場（市松）
    const [px0, py0, px1, py1] = L.plaza;
    for (let y = py0; y <= py1; y++) for (let x = px0; x <= px1; x++) cob(x, y, (x + y) % 2);
    // 外周の木
    for (let x = 0; x < mw; x++) {
      treeAt(m, x, 0, reg.theme, rng, true); treeAt(m, x, 1, reg.theme, rng, true);
      if (x < L.ns[0] || x > L.ns[1]) { treeAt(m, x, mh - 1, reg.theme, rng, true); if (!small) treeAt(m, x, mh - 2, reg.theme, rng, true); }
    }
    for (let y = 2; y < mh; y++) for (const x of [0, 1, mw - 2, mw - 1]) if (!street[y * mw + x]) treeAt(m, x, y, reg.theme, rng, true);
    for (let i = 0; i < mw * mh; i++) if (m.solid[i]) m.used[i] = 1;
    // 施設（教会を最初に、掲示板は広場へ）
    const facs = t.facilities.filter(f => f !== 'board').sort((a, b) => (b === 'church') - (a === 'church'));
    const others = [];
    for (const r in H.D.towns.list) if (H.D.towns.list[r].roof !== roof) others.push(H.D.towns.list[r].roof);
    let homeN = 0;
    L.lots.forEach(([lx, dr], i) => {
      const f = facs[i];
      if (f) {
        const spr = f === 'church' ? 'church_' + roof : 'house_' + roof;
        placeBuilding(m, spr, lx, dr, f, tid);
        decoAt(m, 'sign_' + f, lx + 2, dr);
        decoAt(m, f === 'shop' || f === 'smith' || f === 'inn' ? (rng() < 0.5 ? 'barrel' : 'crate') : 'flowerbed' + (i % 2), lx - 2, dr);
        if (f === 'shop' && !small) decoAt(m, 'crate', lx - 2, dr - 1);
        m.lights.push({ x: lx * T + 8, y: dr * T - 4, r: 40, col: 'rgba(255,200,120,', night: true });
      } else {
        const v = rng();
        const rf = rng() < 0.6 ? roof : others[Math.floor(rng() * others.length)];
        const spr = 'house_' + rf + (v < 0.33 ? '' : v < 0.66 ? '_r0' : '_r1');
        const enter = (i % 2 === 0 || small) ? 'home' + (homeN++) : null;
        const bb = placeBuilding(m, spr, lx, dr, enter, tid);
        decoAt(m, 'flowerbed' + (i % 2), bb.a - 1, dr);
        decoAt(m, rng() < 0.5 ? 'planter' : 'barrel', bb.b + 1, dr);
        m.lights.push({ x: lx * T + 8, y: dr * T - 4, r: 30, col: 'rgba(255,200,120,', night: true });
      }
    });
    for (let i = 0; i < mw * mh; i++) if (m.solid[i]) m.used[i] = 1;
    // 戸口の前は空けておく
    for (const ex of m.exits) for (let y = ex.y0; y <= ex.y0 + 1; y++) m.used[y * mw + ex.x0] = 1;
    // 広場：噴水（小さな集落は焚き火）・ベンチ・掲示板
    const [cx, cy] = L.center;
    if (!small) {
      addObj(m, { type: 'deco', spr: 'fountain', x: cx * T + 8, y: (cy + 1) * T, anim: 3 });
      stamp(m, cx - 1, cy, 3, 1);
      for (let x = cx - 1; x <= cx + 1; x++) for (let y = cy - 1; y <= cy + 1; y++) m.used[y * mw + x] = 1;
      m.lights.push({ x: cx * T + 8, y: cy * T, r: 56, col: 'rgba(160,210,255,', night: true });
    } else {
      addObj(m, { type: 'deco', spr: 'campfire', x: cx * T + 8, y: (cy + 1) * T - 2, anim: 2 });
      stamp(m, cx, cy, 1, 1); m.used[cy * mw + cx] = 1;
      m.lights.push({ x: cx * T + 8, y: cy * T + 8, r: 70, col: 'rgba(255,170,80,', always: true });
    }
    if (t.facilities.includes('board')) {
      const bx = px0 + 1, by = py0 + 1;
      addObj(m, { type: 'building', spr: 'board', x: bx * T + 8, y: (by + 1) * T - 1 });
      m.solid[by * mw + bx] = SOLID; m.used[by * mw + bx] = 1;
      addObj(m, { type: 'npc', spr: null, x: bx * T + 8, y: (by + 1) * T + 4, fac: 'board', name: '依頼掲示板', label: FAC_NAMES.board, invisible: true });
    }
    const benchAt = (x, y) => { const o = decoAt(m, 'bench', x, y); if (o) { o.x += 4; if (W.inb(m, x + 1, y) && !m.used[y * mw + x + 1]) { m.solid[y * mw + x + 1] = SOLID; m.used[y * mw + x + 1] = 1; } } };
    if (!small) {
      benchAt(px0 + 2, py1 - 1); benchAt(px1 - 3, py1 - 1); benchAt(px1 - 3, py0 + 1);
      decoAt(m, 'planter', px0, py0); decoAt(m, 'planter', px1, py0); decoAt(m, 'planter', px0, py1); decoAt(m, 'planter', px1, py1);
      decoAt(m, 'cart', px0 + 2, py0 + 4);
      for (const [x, y] of [[px0 + 1, py0], [px1 - 1, py0], [px0 + 1, py1], [px1 - 1, py1]]) { const o = decoAt(m, 'lamppost', x, y, { o: { y: y * T + 15 } }); if (o) m.lights.push({ x: x * T + 8, y: y * T - 14, r: 52, col: 'rgba(255,210,130,', night: true }); }
    } else benchAt(px0 + 1, py1 - 1);
    // 街灯
    const inPlaza = (x, y) => x >= px0 && x <= px1 && y >= py0 && y <= py1;
    const lamp = (x, y) => { if (inPlaza(x, y)) return; const o = decoAt(m, 'lamppost', x, y, { o: { y: y * T + 15 } }); if (o) m.lights.push({ x: x * T + 8, y: y * T - 14, r: 52, col: 'rgba(255,210,130,', night: true }); };
    for (const [y0, y1] of L.ew) for (let x = 4; x < mw - 3; x += 6) { lamp(x, y0 - 1); }
    for (let y = L.ew[0][1] + 3; y < mh - 2; y += 5) { lamp(L.ns[0] - 1, y); lamp(L.ns[1] + 1, y); }
    // 井戸と庭
    const wellSpots = small ? [[3, 13]] : [[7, 13], [40, 13]];
    for (const [wx, wy] of wellSpots) {
      if (m.used[wy * mw + wx] || m.used[wy * mw + wx + 1]) continue;
      addObj(m, { type: 'deco', spr: 'well', x: wx * T + 16, y: (wy + 1) * T });
      m.solid[wy * mw + wx] = m.solid[wy * mw + wx + 1] = SOLID; m.used[wy * mw + wx] = m.used[wy * mw + wx + 1] = 1;
    }
    for (let y = 2; y < mh - 2; y++) for (let x = 2; x < mw - 2; x++) {
      const k = y * mw + x;
      if (m.used[k] || street[k]) continue;
      // 通りに面したところは歩けるように空けておく
      let nearSt = false;
      for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) if (street[(y + dy) * mw + x + dx]) nearSt = true;
      const r = rng();
      if (!nearSt && r < 0.10) treeAt(m, x, y, reg.theme, rng, false), m.used[k] = 1;
      else if (!nearSt && r < 0.16) decoAt(m, 'flowerbed' + (x % 2), x, y);
      else if (!nearSt && r < 0.19) decoAt(m, 'fence', x, y);
      else if (r < 0.22 && !nearSt) decoAt(m, reg.theme + '_bush', x, y);
    }
    // 住民（物語の台詞を持つ人）と世間話をする人、野良猫
    const walkable = [];
    for (let y = 2; y < mh - 2; y++) for (let x = 2; x < mw - 2; x++) if (!m.solid[y * mw + x] && street[y * mw + x]) walkable.push([x, y]);
    m.walkable = walkable;
    const spot = () => walkable[Math.floor(rng() * walkable.length)];
    (t.talk || []).forEach(tk => {
      const [x, y] = spot();
      const id = tk.spr.replace('npc_', '');
      addObj(m, { type: 'npc', spr: tk.spr, walk: id, x: x * T + 8, y: y * T + 10, talk: tk.lines, name: tk.name, wander: true });
    });
    const nChat = small ? 2 : 6;
    for (let i = 0; i < nChat; i++) { const [x, y] = spot(); addChatter(m, rng, x * T + 8, y * T + 10); }
    const nCat = small ? 1 : 3;
    for (let i = 0; i < nCat; i++) { const [x, y] = spot(); addCat(m, rng, x * T + 8, y * T + 10); }
    // 出口（下）
    m.exits.push({ x0: L.ns[0], y0: mh - 1, x1: L.ns[1], y1: mh - 1, to: 'field:' + t.region, entry: 'town' });
    m.entries.south = { x: (L.ns[0] + 1) * T + 8, y: (mh - 3) * T };
    m.entries.church = m.entries.door_church || { x: cx * T + 8, y: (cy + 2) * T + 8 };
    m.bgm = 'town_' + tid;
    m.safe = true;
    delete m.used;
    prerender(m);
    return m;
  };

  // ---- 建物の中 ---------------------------------------------------------------
  W.buildInterior = function (id) {
    const [tid, key] = id.split(':');
    const t = H.D.towns.list[tid];
    const fac = key.startsWith('home') ? 'home' : key;
    const sz = { church: [16, 13], inn: [16, 11], library: [16, 11], home: [12, 9] }[fac] || [14, 11];
    const mw = sz[0], mh = sz[1];
    const m = newMap('interior', id, mw, mh, H.D.regions.list[t.region].theme);
    m.used = new Uint8Array(mw * mh);
    m.town = tid; m.region = t.region; m.fac = fac;
    m.name = t.name + '　' + (fac === 'home' ? '民家' : fac === 'inn' ? t.inn : fac === 'church' ? t.church : FAC_NAMES[fac]);
    const rng = H.mulberry(id.length * 131 + key.charCodeAt(key.length - 1) * 17 + tid.length);
    const stone = fac === 'church' || fac === 'smith' || fac === 'arena';
    const wallN = stone ? 'in_stonewall' : 'in_plaster';
    const cx = Math.floor(mw / 2);
    for (let y = 0; y < mh; y++) for (let x = 0; x < mw; x++) {
      const k = y * mw + x;
      const edge = x === 0 || x === mw - 1 || y === 0 || y === mh - 1;
      if (y === mh - 1 && (x === cx - 1 || x === cx)) { m.ground[k] = stone ? 'in_stone0' : 'in_wood0'; continue; }
      if (edge) { m.ground[k] = 'in_top'; m.solid[k] = SOLID; m.used[k] = 1; continue; }
      if (y === 1) {
        let d = '';
        if (fac === 'church') d = (x % 3 === 0) ? '_stained' : '';
        else if (x === 3 || x === mw - 4) d = '_window';
        else if ((fac === 'inn' || fac === 'home') && x === cx + 2) d = '_painting';
        m.ground[k] = wallN + d; m.solid[k] = SOLID; m.used[k] = 1; continue;
      }
      m.ground[k] = (stone ? 'in_stone' : 'in_wood') + ((x * 3 + y * 5) % 7 === 0 ? 1 : 0);
    }
    if (fac === 'church') for (let y = 3; y < mh - 1; y++) for (const x of [cx - 1, cx]) m.ground[y * mw + x] = 'in_carpet';
    // 家具
    const put = (spr, px, py, tiles, o) => {
      for (const [x, y] of tiles || []) { m.solid[y * mw + x] = SOLID; m.used[y * mw + x] = 1; }
      return addObj(m, Object.assign({ type: 'deco', spr, x: px, y: py }, o || {}));
    };
    const keeper = (px, py) => {
      const n = t.npcs[fac];
      if (n) addObj(m, { type: 'npc', spr: n.spr, x: px, y: py, fac, name: n.name, label: FAC_NAMES[fac], reach: 22 });
    };
    const shelvesBack = (cols, kinds) => cols.forEach((c, i) => put(kinds[i % kinds.length], c * T + 8, 3 * T, [[c, 2]]));
    const counterAt = (spr, tcx, row) => { // tcx: 中心がタイル境目
      const w = H.sprInfo(spr)[2] / T;
      const tiles = []; for (let x = Math.round(tcx - w / 2); x < Math.round(tcx + w / 2); x++) tiles.push([x, row]);
      put(spr, tcx * T, (row + 1) * T, tiles);
    };
    switch (fac) {
      case 'shop': case 'appraise': {
        const kinds = fac === 'shop' ? ['shelf_goods', 'shelf_potion'] : ['shelf_book', 'shelf_potion', 'shelf_book2'];
        shelvesBack([1, 2, 4, 9, 11, 12], kinds);
        counterAt('counter', cx, 5); keeper(cx * T, 4 * T + 10);
        put('rug', cx * T, 8 * T + 12, null, { flat: true });
        put('barrel', 1 * T + 8, 9 * T + 15, [[1, 9]]); put('crate', 1 * T + 8, 8 * T + 15, [[1, 8]]);
        put('planter', 12 * T + 8, 9 * T + 15, [[12, 9]]);
        put('barrel', 3 * T + 8, 5 * T + 15, [[3, 5]]); put('crate', 10 * T + 8, 5 * T + 15, [[10, 5]]);
        break;
      }
      case 'inn': {
        counterAt('counter_s', 3, 4); keeper(3 * T, 3 * T + 10);
        put('shelf_goods', 1 * T + 8, 3 * T, [[1, 2]]);
        put('hearth', cx * T, 3 * T + 2, [[cx - 1, 2], [cx, 2]]);
        m.lights.push({ x: cx * T, y: 2 * T + 8, r: 60, col: 'rgba(255,160,70,', flicker: true });
        for (const bx of [12, 14]) put('bed', bx * T + 8, 5 * T, [[bx, 3], [bx, 4]]);
        for (const [tx2, ty2] of [[5, 7], [10, 7]]) {
          put('table', tx2 * T, (ty2 + 1) * T, [[tx2 - 1, ty2], [tx2, ty2]]);
          put('chair', (tx2 - 2) * T + 8, (ty2 + 1) * T, [[tx2 - 2, ty2]]);
          put('chair', (tx2 + 1) * T + 8, (ty2 + 1) * T, [[tx2 + 1, ty2]]);
        }
        put('barrel', 14 * T + 8, 9 * T + 15, [[14, 9]]); put('barrel', 1 * T + 8, 9 * T + 15, [[1, 9]]);
        put('rug', cx * T, 5 * T + 12, null, { flat: true });
        addChatter(m, rng, 4 * T, 9 * T, [2, 5, 13, 9]);
        break;
      }
      case 'church': {
        put('altar', cx * T, 4 * T, [[cx - 1, 2], [cx, 2], [cx - 1, 3], [cx, 3]]);
        put('candle', (cx - 3) * T + 8, 4 * T, [[cx - 3, 3]]); put('candle', (cx + 2) * T + 8, 4 * T, [[cx + 2, 3]]);
        m.lights.push({ x: cx * T, y: 2 * T, r: 70, col: 'rgba(255,230,160,' });
        keeper(cx * T, 5 * T + 6);
        for (const row of [7, 9]) {
          put('pew', 4 * T, (row + 1) * T - 2, [[3, row], [4, row], [5, row]]);
          put('pew', 12 * T, (row + 1) * T - 2, [[11, row], [12, row], [10, row]]);
        }
        put('planter', 1 * T + 8, 3 * T + 15, [[1, 3]]); put('planter', 14 * T + 8, 3 * T + 15, [[14, 3]]);
        put('candle', 1 * T + 8, 11 * T + 15, [[1, 11]]); put('candle', 14 * T + 8, 11 * T + 15, [[14, 11]]);
        m.entries.altar = { x: cx * T, y: 6 * T + 12 };
        addChatter(m, rng, 3 * T, 11 * T, [2, 10, 13, 11]).walk = 'oldwoman';
        break;
      }
      case 'smith': {
        put('forge', 3 * T, 3 * T + 2, [[2, 2], [3, 2]], { anim: 2 });
        m.lights.push({ x: 3 * T, y: 2 * T + 10, r: 70, col: 'rgba(255,140,50,', flicker: true });
        put('weaponrack', 10 * T, 3 * T + 2, [[9, 2], [10, 2]]); put('weaponrack', 12 * T + 4, 3 * T + 2, [[12, 2]]);
        counterAt('counter_s', cx, 5); keeper(cx * T, 4 * T + 10);
        put('anvil', 3 * T + 8, 6 * T + 12, [[3, 6]]);
        put('barrel', 12 * T + 8, 9 * T + 15, [[12, 9]]); put('crate', 1 * T + 8, 9 * T + 15, [[1, 9]]); put('crate', 12 * T + 8, 8 * T + 15, [[12, 8]]);
        break;
      }
      case 'library': {
        shelvesBack([1, 2, 3, 4, 5, 10, 11, 12, 13, 14], ['shelf_book', 'shelf_book2']);
        for (const c of [1, 2, 13, 14]) put(c % 2 ? 'shelf_book' : 'shelf_book2', c * T + 8, 6 * T, [[c, 5]]);
        counterAt('counter_s', cx, 4); keeper(cx * T, 3 * T + 10);
        put('rug', cx * T, 7 * T + 12, null, { flat: true });
        for (const tx2 of [4, 12]) {
          put('table', tx2 * T, 9 * T, [[tx2 - 1, 8], [tx2, 8]]);
          put('chair', (tx2 - 2) * T + 8, 9 * T, [[tx2 - 2, 8]]);
        }
        put('candle', 6 * T + 8, 4 * T + 15, [[6, 4]]); put('candle', 9 * T + 8, 4 * T + 15, [[9, 4]]);
        break;
      }
      case 'arena': {
        put('weaponrack', 2 * T, 3 * T + 2, [[1, 2], [2, 2]]); put('weaponrack', 12 * T, 3 * T + 2, [[11, 2], [12, 2]]);
        counterAt('counter', cx, 5); keeper(cx * T, 4 * T + 10);
        put('barrel', 1 * T + 8, 9 * T + 15, [[1, 9]]); put('barrel', 12 * T + 8, 9 * T + 15, [[12, 9]]);
        put('crate', 1 * T + 8, 8 * T + 15, [[1, 8]]);
        addChatter(m, rng, 10 * T, 8 * T, [2, 6, 12, 9]).walk = 'guard';
        break;
      }
      default: { // 民家
        put('hearth', 3 * T, 3 * T + 2, [[2, 2], [3, 2]], { anim: 2 });
        m.lights.push({ x: 3 * T, y: 2 * T + 8, r: 50, col: 'rgba(255,160,70,', flicker: true });
        put('bed', 10 * T + 8, 5 * T, [[10, 3], [10, 4]]);
        put(rng() < 0.5 ? 'shelf_goods' : 'shelf_book', 8 * T + 8, 3 * T, [[8, 2]]);
        put('table', 5 * T, 6 * T, [[4, 5], [5, 5]]);
        put('chair', 3 * T + 8, 6 * T, [[3, 5]]); put('chair', 6 * T + 8, 6 * T, [[6, 5]]);
        put('planter', 10 * T + 8, 7 * T + 15, [[10, 7]]);
        put('rug', cx * T, 7 * T + 4, null, { flat: true });
        addChatter(m, rng, 3 * T, 7 * T + 8, [1, 3, 10, 7]);
        if (rng() < 0.6) addCat(m, rng, 8 * T, 7 * T, [1, 3, 10, 7]);
      }
    }
    // 出口
    put('exitmat', cx * T, (mh - 1) * T + 8, null, { flat: true });
    m.exits.push({ x0: cx - 1, y0: mh - 1, x1: cx, y1: mh - 1, to: 'town:' + tid, entry: 'door_' + key });
    m.entries.door = { x: cx * T, y: (mh - 2) * T + 8 };
    m.walkable = [];
    for (let y = 2; y < mh - 1; y++) for (let x = 1; x < mw - 1; x++) if (!m.solid[y * mw + x]) m.walkable.push([x, y]);
    m.bgm = 'town_' + tid;
    m.safe = true;
    delete m.used;
    prerender(m);
    // 壁の下の影
    for (const c of m.canvas) {
      const g = c.getContext('2d');
      const gr = g.createLinearGradient(0, 2 * T, 0, 2 * T + 10);
      gr.addColorStop(0, 'rgba(0,0,0,0.4)'); gr.addColorStop(1, 'rgba(0,0,0,0)');
      g.fillStyle = gr; g.fillRect(T, 2 * T, (mw - 2) * T, 10);
      g.fillStyle = 'rgba(0,0,0,0.25)'; g.fillRect(T, 2 * T, 3, (mh - 3) * T); g.fillRect((mw - 1) * T - 3, 2 * T, 3, (mh - 3) * T);
      g.fillStyle = 'rgba(0,0,0,0.85)'; g.fillRect((cx - 1) * T, (mh - 1) * T + 8, 2 * T, 8);
    }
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

  // ---- 草と道・水の境目 -------------------------------------------------------
  // 四角いマスの角を丸め、草がでこぼこに食い込む縁を作る（周囲8マスの並びごとに一度だけ作って使い回す）
  const EDGE_N = [[1, 1, 2, 2, 1, 0, 0, 1, 2, 3, 3, 2, 1, 0, 1, 1], [1, 0, 0, 1, 2, 3, 2, 1, 1, 0, 1, 2, 2, 3, 2, 1]];
  const edgeCache = {};
  let edgeTmp = null;
  function edgeTile(key, v) {
    const id = key + ':' + v;
    if (edgeCache[id]) return edgeCache[id];
    const n = EDGE_N[v], has = i => (key >> i) & 1; // 0=上 1=右 2=下 3=左 4=右上 5=右下 6=左下 7=左上
    const cov = (x, y) => {
      if (x < 0 || y < 0 || x > 15 || y > 15) return false;
      if (has(0) && y < 1 + n[x]) return true;
      if (has(2) && 15 - y < 1 + n[15 - x]) return true;
      if (has(3) && x < 1 + n[y]) return true;
      if (has(1) && 15 - x < 1 + n[15 - y]) return true;
      const R = 9;
      for (const [a, b, cx, cy] of [[0, 3, R, R], [0, 1, 15 - R, R], [2, 1, 15 - R, 15 - R], [2, 3, R, 15 - R]]) {
        if (!has(a) || !has(b)) continue;
        const dx = x - cx, dy = y - cy;
        if ((cx === R ? dx < 0 : dx > 0) && (cy === R ? dy < 0 : dy > 0) && Math.hypot(dx, dy) > R - 1 - n[(x + y) % 16] * 0.5) return true;
      }
      for (const [i, cx, cy] of [[4, 15, 0], [5, 15, 15], [6, 0, 15], [7, 0, 0]]) if (has(i) && Math.hypot(x - cx, y - cy) < 2 + n[(x * 3 + y) % 16] * 0.6) return true;
      return false;
    };
    const mk = () => { const c = document.createElement('canvas'); c.width = c.height = T; return c; };
    const cover = mk(), rim = mk(), gc = cover.getContext('2d'), gr = rim.getContext('2d');
    gc.fillStyle = '#000';
    for (let y = 0; y < T; y++) for (let x = 0; x < T; x++) {
      if (cov(x, y)) { gc.fillRect(x, y, 1, 1); continue; }
      // 草の縁が落とす影（上側の縁ほど濃い）
      const a = cov(x, y - 1) ? 0.42 : cov(x, y - 2) ? 0.24 : cov(x - 1, y) || cov(x + 1, y) ? 0.26 : cov(x, y + 1) ? 0.2 : 0;
      if (a) { gr.fillStyle = 'rgba(10,16,8,' + a + ')'; gr.fillRect(x, y, 1, 1); }
    }
    return edgeCache[id] = { cover, rim };
  }
  function drawEdges(m, g) {
    if (!edgeTmp) { edgeTmp = document.createElement('canvas'); edgeTmp.width = edgeTmp.height = T; }
    const tg = edgeTmp.getContext('2d');
    const type = (x, y) => { if (x < 0 || y < 0 || x >= m.w || y >= m.h) return -1; const n = m.ground[y * m.w + x] || ''; return n.endsWith('_w') ? 2 : n.endsWith('_path') ? 1 : 0; };
    for (let y = 0; y < m.h; y++) for (let x = 0; x < m.w; x++) {
      const t = type(x, y); if (t < 1) continue;
      const land = (dx, dy) => { const o = type(x + dx, y + dy); return o >= 0 && o !== t; };
      const N = land(0, -1), E = land(1, 0), S = land(0, 1), W_ = land(-1, 0);
      let key = (N ? 1 : 0) | (E ? 2 : 0) | (S ? 4 : 0) | (W_ ? 8 : 0);
      if (!N && !E && land(1, -1)) key |= 16;
      if (!S && !E && land(1, 1)) key |= 32;
      if (!S && !W_ && land(-1, 1)) key |= 64;
      if (!N && !W_ && land(-1, -1)) key |= 128;
      if (!key) continue;
      const e = edgeTile(key, (x * 7 + y * 13) % 3 === 0 ? 1 : 0);
      tg.globalCompositeOperation = 'source-over'; tg.clearRect(0, 0, T, T);
      H.spr(tg, m.theme + '_g' + ((x * 5 + y * 3) % 4), 0, 0, 0);
      tg.globalCompositeOperation = 'destination-in'; tg.drawImage(e.cover, 0, 0);
      g.drawImage(e.rim, x * T, y * T);
      g.drawImage(edgeTmp, x * T, y * T);
    }
  }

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
      const soft = m.kind === 'field';
      if (soft) drawEdges(m, g);
      // 水辺の縁取りと、壁の下の影
      for (let y = 0; y < m.h; y++) for (let x = 0; x < m.w; x++) {
        const k = y * m.w + x;
        const isW = m.ground[k] && m.ground[k].endsWith('_w');
        if (isW && !soft) {
          // 岸の内側に影を落として水の形を見やすくする
          const dry = (xx, yy) => xx >= 0 && yy >= 0 && xx < m.w && yy < m.h && !(m.ground[yy * m.w + xx] || '').endsWith('_w');
          if (dry(x, y - 1)) { g.fillStyle = 'rgba(0,0,0,0.4)'; g.fillRect(x * T, y * T, T, 3); }
          if (dry(x, y + 1)) { g.fillStyle = 'rgba(0,0,0,0.3)'; g.fillRect(x * T, y * T + T - 1, T, 1); }
          if (dry(x - 1, y)) { g.fillStyle = 'rgba(0,0,0,0.3)'; g.fillRect(x * T, y * T, 1, T); }
          if (dry(x + 1, y)) { g.fillStyle = 'rgba(0,0,0,0.3)'; g.fillRect(x * T + T - 1, y * T, 1, T); }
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

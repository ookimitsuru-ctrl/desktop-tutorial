// play.js — 探索・戦闘シーン：場所の移動、湧き、昼夜と天候、仕掛け、死亡、ボス、灯台、描画
'use strict';
(function () {
  const T = H.T;
  const E = H.Ent, C = H.C, W = H.World, IT = H.Items;
  const PL = H.Play = {};
  let uid = 1;
  const cache = {};

  PL.newState = function () {
    H.S = {
      map: null, pl: null, enemies: [], projs: [], hazards: [], rings: [], fx: [], nums: [], pickups: [], zonesFx: [], timers: [],
      cam: { x: 0, y: 0 }, hitstop: 0, shake: { a: 0, t: 0, d: 0 }, frame: 0, night: false, weather: 'clear', lock: null,
      der: null, toasts: [], boss: null, cutscene: null, redFlash: 0, warn: null, inter: null, sat: 1, satTarget: 1,
      ash: [], weatherP: [], pull: null, spawnT: 0, envT: {}, bossCalls: [], fade: 0, fadeCol: '#000', banner: null,
      sanctuaryOn: false, plHidden: false, noticeMarks: [],
    };
  };

  // ---- 場所 -------------------------------------------------------------------
  PL.locKey = loc => loc.kind + ':' + loc.id + (loc.floor ? ':' + loc.floor : '');
  PL.getMap = function (loc) {
    const k = PL.locKey(loc);
    if (loc.kind === 'field' || loc.kind === 'town' || loc.kind === 'interior') {
      if (!cache[k]) cache[k] = loc.kind === 'field' ? W.buildField(loc.id) : loc.kind === 'town' ? W.buildTown(loc.id) : W.buildInterior(loc.id);
      return cache[k];
    }
    if (loc.kind === 'dungeon') return W.buildFloor(loc.id, loc.floor);
    if (loc.kind === 'boss') return W.buildBossRoom(loc.id);
    if (loc.kind === 'arena') return W.buildArenaPit();
  };

  PL.enter = function (loc, entry, opts) {
    opts = opts || {};
    const S = H.S, P = H.P;
    const m = PL.getMap(loc);
    S.map = m; S.loc = loc;
    S.allies = []; S.enemies = []; S.projs = []; S.hazards = []; S.rings = []; S.pickups = []; S.zonesFx = []; S.timers = []; S.fx = []; S.nums = [];
    S.boss = null; S.lock = null; S.warn = null; S.pull = null; S.wboss = null; S.bossDoorClosed = false; S.inter = null;
    H.input.clearBuf();
    S.windWarn = S.windOn = S.boltWarn = false; S.boltFlash = 0; S.envT = {}; S.pitFight = false; S.camPeek = null; S.slowmo = 0; S.hitstop = 0;
    const e = (entry && m.entries[entry]) || m.entries.start || m.entries.up || m.entries.town || m.entries.south || m.entries.west || { x: m.w * T / 2, y: m.h * T / 2 };
    const pl = S.pl || E.newPlayer(e.x, e.y);
    pl.x = (opts.x !== undefined ? opts.x : e.x); pl.y = (opts.y !== undefined ? opts.y : e.y);
    pl.state = 'idle'; pl.kbx = pl.kby = 0; pl.vx = pl.vy = 0; pl.inv = 1.0; pl.stairCD = 1.0;
    S.pl = pl;
    PL.unstick(pl, m);
    P.loc = { kind: loc.kind, id: loc.id, floor: loc.floor || 0, entry: entry || null };
    // 地点ごとの処理
    if (loc.kind === 'town') {
      P.lastTown = loc.id; P.visited[loc.id] = true;
      const t = H.D.towns.list[loc.id];
      if (t.church) P.church = loc.id;
    }
    if (loc.kind === 'interior') { P.lastTown = m.town; P.visited[m.town] = true; }
    if (m.walkable) PL.resetTownLife(m);
    if (loc.kind === 'field') {
      S.region = loc.id; P.seen[loc.id] = true;
      PL.updateLighthouses();
      PL.spawnField(true);
      PL.rollWanderBoss();
    } else S.region = (m.region || (m.dungeon && H.D.dungeons.list[m.dungeon].region) || 'plains');
    if (loc.kind === 'dungeon') {
      const D = H.D.dungeons.list[loc.id];
      if (m.lamp) { P.lamps[loc.id] = P.lamps[loc.id] || []; if (!P.lamps[loc.id].includes(loc.floor)) { P.lamps[loc.id].push(loc.floor); PL.toast('灯の間に到着した。ワープ盤が使えるようになった', '#a0f0ff'); } }
      PL.spawnDungeon();
      if (m.arena) PL.startArenaBoss();
      PL.reapplyMapState();
    }
    if (loc.kind === 'boss') PL.startArenaBoss();
    if (loc.kind === 'arena') PL.startPitFight();
    // 落とし袋
    if (P.dropBag && P.dropBag.loc === PL.locKey(loc)) S.pickups.push({ type: 'bag', x: P.dropBag.x, y: P.dropBag.y, gold: P.dropBag.gold, t: 0 });
    // 音楽と色
    PL.updateMusic(true);
    PL.updateSat(true);
    if (!(S.banner && S.banner.boss && S.banner.t === 0)) S.banner = { text: m.name, t: 0 };
    S.cam.x = pl.x - H.W / 2; S.cam.y = pl.y - H.H / 2; PL.clampCam();
    S.fade = 1; S.fadeDir = -1;
    S.der = IT.derive(P);
    if (H.Party) H.Party.onEnter();
    if (!opts.noSave) PL.autosave();
  };
  // 死んだ階の仕掛けは最初に戻るが、マップは毎回作り直すので状態は自然に初期化される
  PL.reapplyMapState = function () { };

  PL.travel = function (loc, entry, opts) {
    const S = H.S;
    if (S.transition) return;
    S.transition = { t: 0, loc, entry, opts };
    S.fadeDir = 1;
  };

  // ---- 湧き -------------------------------------------------------------------
  PL.spawnEnemy = function (id, lv, x, y, opts) {
    const e = E.newEnemy(id, lv, x, y, opts || {});
    e.uid = uid++;
    if (opts && opts.state) { e.state = opts.state; e.alert = 2; }
    H.S.enemies.push(e);
    return e;
  };
  PL.spawnField = function (initial) {
    const S = H.S, m = S.map, P = H.P;
    const R = H.D.regions.list[m.region];
    const lit = !!P.lit[m.region];
    for (let zi = 0; zi < m.zones.length; zi++) {
      const z = m.zones[zi];
      const alive = S.enemies.filter(e => e.zone === zi && !e.dead && !e.isBoss).length;
      let need = z.max - alive;
      if (!initial) need = Math.min(need, 1);
      for (let i = 0; i < need; i++) {
        const c = z.cells[Math.floor(Math.random() * z.cells.length)]; if (!c) break;
        const x = c[0] * T + 8, y = c[1] * T + 8;
        const dp = H.dist(x, y, S.pl.x, S.pl.y);
        if (dp < (initial ? 9 : 14) * T) continue;
        if (!initial && Math.abs(x - S.pl.x) < H.W / 2 + 16 && Math.abs(y - S.pl.y) < H.H / 2 + 16) continue;
        let id = H.pick(R.mobs);
        if (S.night && Math.random() < 0.35) id = R.night;
        const md = H.D.monsters.list[id];
        const lv = H.ri(z.lv[0], z.lv[1]);
        let mul = (lit ? H.D.regions.field.relightMul : 1) * (S.night ? H.D.regions.field.nightMul : 1);
        const n = md.group ? H.ri(2, md.group) : 1;
        for (let g = 0; g < n; g++) {
          PL.spawnEnemy(id, lv, x + g * 10 - n * 5, y + (g % 2) * 8, { zone: zi, region: m.region, mul, elite: Math.random() < H.D.monsters.formula.eliteChance });
        }
      }
    }
  };
  PL.spawnDungeon = function () {
    const S = H.S, m = S.map;
    if (!m.zones || !m.zones.length || m.lamp || m.arena) return;
    const D = H.D.dungeons.list[m.dungeon];
    for (const z of m.zones) {
      const r = z.room;
      for (let i = 0; i < z.n; i++) {
        const id = H.pick(D.mobs);
        const x = (r.x + 1 + Math.random() * (r.w - 2)) * T, y = (r.y + 1 + Math.random() * (r.h - 2)) * T;
        if (H.World.blockedPx(m, x, y)) continue;
        const lv = Math.round(H.lerp(D.lv[0] - 2, D.lv[1] + 1, m.floor / D.floors));
        PL.spawnEnemy(id, lv, x, y, { dungeon: true, room: r, elite: Math.random() < 0.08 });
      }
    }
  };
  PL.rollWanderBoss = function () {
    const S = H.S, P = H.P, m = S.map;
    const R = H.D.regions.list[m.region];
    const id = R.wboss;
    const last = P.wbossDay[id];
    if (last !== undefined && P.day - last < H.D.regions.field.wbossRespawnDays) return;
    const ch = H.D.regions.field.wbossChance[S.night ? 'night' : 'day'];
    if (Math.random() >= ch && !PL.forceWboss) return;
    const p = m.patrol[0];
    const e = PL.spawnEnemy(id, R.lv[1] + 2, p.x, p.y, { patrol: m.patrol, region: m.region });
    e.state = 'wander';
    S.wboss = e;
  };
  PL.startArenaBoss = function () {
    const S = H.S, m = S.map, P = H.P;
    const a = m.arena;
    if (a.tier === 'mid' && P.keys[m.dungeon]) { PL.openStairsDown(); return; }
    const D = H.D.dungeons.list[m.dungeon];
    const lv = a.tier === 'big' ? D.lv[1] + 2 : D.lv[1];
    const e = PL.spawnEnemy(a.boss, lv, a.cx, a.cy, { state: 'chase' });
    e.stT = 2.0;
    S.boss = e; S.lock = e;
    if (a.tier === 'big') { S.bossDoorClosed = true; PL.toast('扉が閉ざされた……', '#ff9070'); H.audio.sfx('door'); }
    S.banner = { text: e.d.name, t: 0, boss: true };
    if (m.dungeon === 'thunder' && a.tier === 'big') PL.markSafeTiles();
  };
  PL.markSafeTiles = function () { // ラートナガの部屋：安全な床
    const m = H.S.map;
    for (let y = 4; y < m.h - 3; y += 5) for (let x = 4; x < m.w - 3; x += 7) {
      m.special[y * m.w + x] = 7; m.special[y * m.w + x + 1] = 7;
    }
  };
  PL.onBossEngage = function (e) {
    const S = H.S;
    if (S.boss === e) return;
    S.boss = e; S.lock = e;
    S.banner = { text: e.d.name, t: 0, boss: true };
    PL.updateMusic();
  };
  PL.onBossPhase = function (e, ph) {
    const S = H.S, m = S.map;
    if (m.pillars && ph === 2) { // 灯の柱が3本に減る
      const p = m.pillars.find(o => !o.gone);
      if (p) { p.gone = true; p.spr = 'pillar_broken'; E.burst(p.x, p.y - 20, '#ffe080', 30, 120); PL.toast('灯の柱が一本、灰に呑まれた！', '#ffb060'); }
    }
  };
  PL.bossCall = function (name) {
    const S = H.S;
    S.bossCalls.push({ text: name, t: 0 });
    if (S.bossCalls.length > 2) S.bossCalls.shift();
  };

  // ---- 倒したとき -------------------------------------------------------------
  PL.killEnemy = function (e, o) {
    const S = H.S, P = H.P;
    if (e.dead) return;
    e.dead = true; e.deathT = 0; e.hp = 0;
    if (S.lock === e) S.lock = null;
    H.audio.sfx('kill');
    E.burst(e.x, e.y - e.h / 2, '#ffffff', 14, 100);
    E.burst(e.x, e.y - e.h / 2, '#b0a0c0', 10, 50, { type: 'smoke', size: 3, add: false, grav: -20, life: 0.8 });
    const F = H.D.monsters.formula;
    // 経験値
    let exp = (F.exp[0] + F.exp[1] * e.lv * e.lv) * (e.elite ? 2 : 1);
    exp *= IT.levelMul(e.lv - P.lv);
    if (e.tier === 'wander') { exp *= F.wanderExp * F.wanderHp * 0.6; if (!P.firstKill[e.id]) exp *= F.firstKillExp; }
    if (e.tier === 'mid') exp *= F.bossExp;
    if (e.tier === 'big') exp *= F.bossExp * 3;
    if (P.rest > 0) exp *= 1 + H.D.balance.restBuff.exp;
    if (e.summoned) exp *= 0.3;
    PL.gainExp(Math.floor(exp));
    // 武器の熟練度
    const wt = S.der.wtype;
    if (wt && !(o && o.magic)) {
      const before = P.wprof[wt];
      P.wprof[wt] += H.clamp(Math.ceil(e.lv / 10), 1, 5) * (e.isBoss ? 5 : 1);
      for (const sk of H.D.balance.skills[wt]) if (before < sk.need && P.wprof[wt] >= sk.need) { PL.toast('武技「' + sk.name + '」を覚えた！', '#ffd080'); H.audio.sfx('levelup'); }
    }
    P.bestiary[e.id] = (P.bestiary[e.id] || 0) + 1;
    // 依頼
    for (const q of P.quests) if (q.type === 'hunt' && q.target === e.id && q.have < q.n) { q.have++; if (q.have >= q.n) PL.toast('依頼達成：' + H.D.monsters.list[e.id].name + '討伐（掲示板へ報告）', '#a0ff90'); }
    // ドロップ
    PL.dropLoot(e);
    if (e.isBoss) PL.onBossDefeated(e);
  };
  PL.gainExp = function (n) {
    const P = H.P, S = H.S;
    if (P.lv >= H.D.balance.player.maxLv || n <= 0) return;
    P.exp += n;
    if (S.pl) E.num(S.pl.x, S.pl.y - 36, '+' + n + ' EXP', '#c0e0ff', false, true);
    while (P.lv < H.D.balance.player.maxLv && P.exp >= IT.expNeed(P.lv)) {
      P.exp -= IT.expNeed(P.lv);
      P.lv++; P.points += H.D.balance.player.points;
      const d = IT.derive(P);
      P.hp = d.maxHp; P.mp = d.maxMp;
      S.der = d;
      PL.toast('レベル ' + P.lv + ' になった！　自由ポイント+3', '#ffe060');
      H.audio.sfx('levelup');
      if (S.pl) { E.ringFx(S.pl.x, S.pl.y - 10, 30, '#ffe060', 0.6, 2); E.burst(S.pl.x, S.pl.y - 10, '#ffe060', 24, 90); }
    }
  };
  PL.dropLoot = function (e) {
    const S = H.S, P = H.P, I = H.D.items, F = H.D.monsters.formula;
    const luck = S.der.stats.luk;
    const gold = Math.floor((F.gold[0] + F.gold[1] * e.lv) * H.rr(0.7, 1.3) * (e.elite ? 2 : 1) * (e.isBoss ? 10 : 1));
    S.pickups.push({ type: 'gold', x: e.x, y: e.y, n: gold, t: 0, vx: H.rr(-30, 30), vy: -60, z: 0 });
    const regionId = S.region;
    const mul = e.elite ? I.drops.eliteMul : 1;
    if (!e.isBoss) {
      const mat = S.map.kind === 'dungeon' ? (Math.random() < 0.5 ? 'mat_dungeon' : H.D.regions.list[regionId].material) : H.D.regions.list[regionId].material;
      if (Math.random() < I.drops.normalMat * mul) S.pickups.push({ type: 'mat', id: mat, x: e.x + H.rr(-6, 6), y: e.y, t: 0, vy: -50, z: 0 });
      if (e.elite || Math.random() < I.drops.normalEquip * mul * (1 + luck * 0.01)) PL.dropEquip(IT.gen(e.lv + H.ri(-2, 2), { luck, region: regionId, minRarity: e.elite ? 1 : undefined }), e.x, e.y);
      // 夜限定素材
      if (e.d.night && Math.random() < 0.3) S.pickups.push({ type: 'mat', id: 'mat_rock', x: e.x, y: e.y, t: 0, vy: -50, z: 0 });
      return;
    }
    if (e.tier === 'wander') {
      S.pickups.push({ type: 'mat', id: e.d.drop, x: e.x, y: e.y, t: 0, vy: -70, z: 0 });
      const first = !P.firstKill[e.id];
      if (first || Math.random() < I.drops.wanderLegend) PL.dropEquip(IT.gen(e.lv, { legend: e.d.legend, region: regionId }), e.x + 10, e.y);
      PL.dropEquip(IT.gen(e.lv, { luck, region: regionId, minRarity: 2 }), e.x - 10, e.y);
    } else if (e.tier === 'mid') {
      S.pickups.push({ type: 'mat', id: 'core_mid', x: e.x, y: e.y, t: 0, vy: -70, z: 0 });
      PL.dropEquip(IT.gen(e.lv, { luck, region: regionId, minRarity: 3 }), e.x - 10, e.y);
    } else if (e.tier === 'big') {
      const first = !P.bossKilled[e.id];
      if (first) PL.dropEquip(IT.gen(e.lv, { legend: e.d.legend, region: regionId }), e.x + 12, e.y);
      PL.dropEquip(IT.gen(e.lv, { luck, region: regionId, minRarity: 3 }), e.x - 12, e.y);
    }
  };
  PL.dropEquip = function (it, x, y) {
    H.S.pickups.push({ type: 'equip', item: it, x, y, t: 0, vy: -80, z: 0 });
    if (it.rarity >= 2) H.audio.sfx(it.rarity >= 4 ? 'legend' : 'rare');
  };
  PL.onBossDefeated = function (e) {
    const S = H.S, P = H.P;
    S.slowmo = 1.5;
    E.fx({ type: 'flash', life: 0.8, col: '#ffffff' });
    E.shake(6, 0.8);
    if (S.boss === e) S.boss = null;
    if (e.tier === 'wander') {
      P.wbossDay[e.id] = P.day; P.firstKill[e.id] = true; S.wboss = null;
      PL.toast(e.d.name + 'を倒した！', '#ffd060');
      PL.updateMusic();
    } else if (e.tier === 'mid') {
      P.keys[S.map.dungeon] = true;
      PL.toast('大扉の鍵を手に入れた！', '#ffd060');
      H.audio.sfx('chest');
      S.timers.push({ t: 1.5, fn: () => PL.openStairsDown() });
      PL.updateMusic();
    } else if (e.tier === 'big') {
      const D = H.D.dungeons.list[S.map.dungeon];
      const first = !P.bossKilled[e.id];
      P.bossKilled[e.id] = true;
      S.bossDoorClosed = false;
      H.audio.stopMusic();
      S.timers.push({ t: 2.2, fn: () => {
        if (!P.books[D.book]) { P.books[D.book] = true; P.read[D.book] = true; PL.toast(H.D.dungeons.books[D.book].name + 'を手に入れた！（封印の力。次の扉が開く）', '#ffe080'); H.audio.sfx('legend'); }
        else PL.toast('最深部に灯がともった', '#ffe080');
      } });
      S.timers.push({ t: 5.0, fn: () => {
        if (e.d.final) { PL.startEnding(); return; }
        PL.travel({ kind: 'field', id: D.region }, 'lighthouse', { relight: first || !P.lit[D.region] });
      } });
    }
  };
  PL.openStairsDown = function () {
    const S = H.S, m = S.map;
    if (!m.stairsDownAt || m.stairsOpen) return;
    m.stairsOpen = true;
    m.objs.push({ type: 'stairs_down', spr: 't_stairs_down', x: m.stairsDownAt.x, y: m.stairsDownAt.y, flat: true });
    E.burst(m.stairsDownAt.x, m.stairsDownAt.y - 8, '#ffe0a0', 20, 80);
  };

  // ---- 灯台 -------------------------------------------------------------------
  PL.updateLighthouses = function () {
    const S = H.S, m = S.map;
    for (const o of m.objs) if (o.type === 'lighthouse') {
      const lit = !!H.P.lit[o.region];
      o.spr = lit ? 'lighthouse_on' : 'lighthouse_off';
      if (lit && !o.lightAdded) { m.lights.push({ x: o.x, y: o.y - 70, r: 140, col: 'rgba(255,230,160,', always: true, lh: true }); o.lightAdded = true; }
    }
    for (const o of m.objs) if (o.type === 'shrine') o.spr = H.P.lit[m.region] ? 'shrine_lit' : 'shrine';
  };
  PL.relight = function () {
    const S = H.S, P = H.P;
    const rid = S.map.region;
    S.cutscene = { type: 'relight', t: 0, rid };
    H.audio.stopMusic();
    S.timers.push({ t: 3.0, fn: () => {
      P.lit[rid] = true;
      PL.updateLighthouses();
      H.audio.sfx('relight');
      E.shake(3, 1.0);
      const lh = S.map.objs.find(o => o.type === 'lighthouse');
      if (lh) { E.ringFx(lh.x, lh.y - 60, 400, '#fff0c0', 2.2, 4); E.burst(lh.x, lh.y - 70, '#fff0a0', 60, 160); }
      S.satTarget = 1;
    } });
    S.timers.push({ t: 6.5, fn: () => {
      S.cutscene = null;
      PL.toast(H.D.regions.list[rid].lighthouse + 'が再点火した！　灰の潮が引いていく', '#fff0a0');
      PL.toast('灯台間のワープが使えるようになった', '#fff0a0');
      PL.updateMusic(true);
      // 地域の通常モンスターが弱くなる：今いる敵にも反映
      for (const e of S.enemies) if (!e.isBoss) { e.maxHp = Math.round(e.maxHp * 0.85); e.hp = Math.min(e.hp, e.maxHp); e.atk *= 0.85; }
      PL.autosave();
    } });
  };
  PL.litList = () => H.D.regions.order.filter(r => H.P.lit[r]);

  // ---- 色（彩度） -------------------------------------------------------------
  PL.updateSat = function (instant) {
    const S = H.S, m = S.map, P = H.P;
    if (!m) return;
    let sat = 1;
    if (m.kind === 'field' || m.kind === 'town' || m.kind === 'interior') {
      const lit = P.lit[m.region];
      sat = lit ? 1 : (m.region === 'ash' ? 0.45 : 0.7);
      if (m.kind !== 'field') sat = lit ? 1 : 0.75;
    } else sat = m.desat || 1;
    if (S.cutscene && S.cutscene.type === 'relight' && !P.lit[S.cutscene.rid]) sat = S.sat;
    S.satTarget = sat;
    if (instant) S.sat = sat;
  };

  // ---- 音楽 -------------------------------------------------------------------
  PL.updateMusic = function (force) {
    const S = H.S, m = S.map;
    if (!m || S.cutscene || S.dead) return;
    let key = m.bgm;
    if (S.boss && !S.boss.dead) {
      const b = S.boss;
      key = b.id === 'elda' ? 'elda' : b.id === 'naruha' ? 'final' : b.tier === 'wander' ? 'wboss' : b.tier === 'mid' ? 'midboss' : 'boss';
    } else if (S.warn) key = 'warn';
    const night = m.kind === 'field' && S.night;
    H.audio.music(key, night);
  };

  // ---- メッセージ -------------------------------------------------------------
  PL.toast = function (text, col) { H.S.toasts.push({ text, col: col || '#fff', t: 0 }); if (H.S.toasts.length > 5) H.S.toasts.shift(); };
  PL.say = function (name, lines, then) { H.Menus.open('talk', { name, lines, then }); };

  // ---- 保存 -------------------------------------------------------------------
  PL.autosave = function () { if (H.P && !H.S.cutscene) PL.saveGame('auto'); };
  PL.saveGame = function (slot) {
    const P = H.P, S = H.S;
    P.savedAt = Date.now();
    if (S.pl) { P.loc.x = Math.round(S.pl.x); P.loc.y = Math.round(S.pl.y); }
    H.save.set('slot_' + slot, P);
  };
  PL.loadGame = function (slot) {
    const P = H.save.get('slot_' + slot, null);
    if (!P) return false;
    H.P = P;
    PL.newState();
    const loc = P.loc || { kind: 'town', id: 'lantu' };
    const safe = loc.kind === 'field' || loc.kind === 'town' || loc.kind === 'interior' ? loc : { kind: 'dungeon', id: loc.id, floor: loc.floor };
    if (loc.kind === 'boss' || loc.kind === 'arena') PL.enter({ kind: 'town', id: P.lastTown }, 'south', { noSave: true });
    else if (loc.kind === 'dungeon') PL.enter(safe, 'up', { noSave: true });
    else PL.enter(safe, null, { noSave: true, x: loc.x || undefined, y: loc.y || undefined });
    return true;
  };

  // ---- 死亡 -------------------------------------------------------------------
  PL.playerDie = function () {
    const S = H.S, P = H.P;
    if (S.dead) return;
    S.dead = { t: 0 };
    S.pl.state = 'dead';
    S.boss = null;
    H.audio.stopMusic();
    H.audio.sfx('die');
    H.vibrate(200);
    if (S.loc.kind === 'arena') { S.dead.arena = true; return; }
    const diff = H.D.balance.difficulty[P.difficulty];
    const lost = Math.floor(P.gold * diff.drop);
    if (lost > 0) {
      let x = S.pl.x, y = S.pl.y;
      let key = PL.locKey(S.loc);
      if (S.loc.kind === 'boss') { key = 'dungeon:' + S.loc.id + ':' + H.D.dungeons.list[S.loc.id].floors; x = 11 * T; y = 12 * T; }
      P.dropBag = { loc: key, x, y, gold: lost, day: P.day };
      P.gold -= lost;
      H.audio.sfx('coin');
    }
    S.dead.lost = lost;
  };
  PL.revive = function () {
    const S = H.S, P = H.P;
    const lost = S.dead.lost || 0;
    const arena = S.dead.arena;
    S.dead = null;
    for (const k of ['poison', 'paralyze', 'freeze', 'blind', 'bleed']) delete P.status[k];
    P.rest = 0;
    S.pl.state = 'idle';
    const d = IT.derive(P);
    P.hp = d.maxHp; P.mp = d.maxMp;
    if (arena) { PL.enter({ kind: 'town', id: 'zamkal' }, 'south'); PL.toast('闘技場で敗れた……参加費は戻らない', '#ff9090'); P.arenaRun = null; return; }
    const town = P.church || 'lantu';
    PL.enterChurch(town);
    H.audio.sfx('bell');
    const lines = H.D.towns.priestLines;
    const line = town === 'haito' ? H.D.towns.haitoPriest : H.pick(lines);
    S.timers.push({ t: 0.8, fn: () => PL.say(H.D.towns.list[town].npcs.church.name, [line].concat(lost ? ['（' + H.fmt(lost) + 'G を落とした。落とし袋は倒れた場所に残っている）'] : [])) });
  };

  // ---- 使う・調べる ----------------------------------------------------------
  PL.useItem = function (id) {
    const S = H.S, P = H.P, pl = S.pl, c = H.D.items.consumables[id];
    if (!c || !(P.cons[id] > 0)) { H.audio.sfx('error'); return; }
    if (id === 'return') {
      if (S.loc.kind === 'boss' && S.bossDoorClosed) { PL.toast('ここでは帰還石は使えない', '#ff9090'); return; }
      if (S.loc.kind === 'arena') { PL.toast('闘技場では使えない', '#ff9090'); return; }
    }
    if (id === 'tent' && (S.map.kind !== 'field' || S.enemies.some(e => !e.dead && e.state === 'chase'))) { PL.toast('ここではテントを張れない', '#ff9090'); return; }
    if (id === 'lens') { H.Menus.open('identify', { lens: true }); return; }
    pl.useT = H.D.items.useTime; pl.useItem = id;
  };
  PL.finishUse = function (id) {
    const S = H.S, P = H.P, pl = S.pl, c = H.D.items.consumables[id], d = S.der;
    if (!(P.cons[id] > 0)) return;
    P.cons[id]--; if (!P.cons[id]) delete P.cons[id];
    if (c.hp) { P.hp = Math.min(d.maxHp, P.hp + c.hp); E.num(pl.x, pl.y - 26, '+' + c.hp, '#60ff80'); H.audio.sfx('drink'); }
    if (c.mp) { P.mp = Math.min(d.maxMp, P.mp + c.mp); E.num(pl.x, pl.y - 34, 'MP+' + c.mp, '#80a0ff'); H.audio.sfx('drink'); }
    if (c.cure) { for (const k of c.cure) delete P.status[k]; H.audio.sfx('heal'); }
    if (c.torch) { P.torch = c.torch; PL.toast('松明に火をつけた', '#ffc080'); H.audio.sfx('fire', 0.5); }
    if (c.bomb) {
      const tx = pl.x + Math.cos(pl.face) * 3 * T, ty = pl.y + Math.sin(pl.face) * 3 * T;
      E.shoot({ x: pl.x, y: pl.y - 10, vx: Math.cos(pl.face) * 120, vy: Math.sin(pl.face) * 120, mine: true, bomb: true, tx, ty, life: 0.4, r: 4, col: '#ff8040' });
    }
    if (c.warp) { H.audio.sfx('tele'); PL.travel({ kind: 'town', id: P.lastTown }, 'south'); }
    if (c.rest) { P.hp = Math.min(d.maxHp, P.hp + Math.floor(d.maxHp * c.rest)); P.mp = Math.min(d.maxMp, P.mp + Math.floor(d.maxMp * c.rest)); H.audio.sfx('heal'); PL.toast('テントで一休みした', '#c0ffc0'); }
  };
  PL.bomb = function (x, y) {
    const S = H.S;
    E.fx({ type: 'pillar', x, y, life: 0.4, col: '#ff6020', r: 2 * T });
    E.burst(x, y, '#ffa040', 26, 120); E.shake(3, 0.2); H.audio.sfx('boom');
    for (const e of S.enemies) if (!e.dead && H.dist(x, y, e.x, e.y) <= 2 * T + e.r) C.playerHit(e, 1.6, { magic: true, elem: 'fire', kb: 1 });
    PL.hitBreakables(x, y, 2 * T, 'fire');
  };
  // 根・氷・岩を壊す（火で）
  PL.hitBreakables = function (x, y, r, elem) {
    const S = H.S, m = S.map;
    for (const o of m.objs) {
      if (o.broken) continue;
      if (H.dist(o.x, o.y - 8, x, y) > r + 10) continue;
      if ((o.type === 'roots' || o.type === 'iceblock') && elem === 'fire') PL.breakGroup(o);
      if (o.type === 'boulder' && elem === 'fire') PL.openCave(o);
    }
  };
  PL.breakGroup = function (o) {
    const m = H.S.map;
    for (const b of m.objs) if (b.group === o.group && !b.broken) {
      b.broken = true; m.solid[b.ty0 * m.w + b.tx0] = 0;
      E.burst(b.x, b.y - 8, b.type === 'roots' ? '#ff9040' : '#c0f0ff', 16, 80);
    }
    m.objs = m.objs.filter(b => !b.broken);
    H.audio.sfx(o.type === 'roots' ? 'fire' : 'ice');
    PL.toast(o.type === 'roots' ? '根が焼け落ちた' : '氷が溶けた', '#ffc080');
  };
  PL.openCave = function (o) {
    const S = H.S, m = S.map, P = H.P;
    if (P.chests[o.key]) return;
    P.chests[o.key] = true;
    m.solid[o.ty0 * m.w + o.tx0] = 0;
    m.objs = m.objs.filter(b => b !== o);
    E.burst(o.x, o.y - 8, '#a09080', 24, 90); H.audio.sfx('boom');
    PL.toast('岩壁が崩れ、隠し洞窟が現れた！', '#ffe0a0');
    const core = { plains: 'core_green', forest: 'core_green', swamp: 'core_teal', desert: 'core_red', mountain: 'core_ice', ash: 'core_ash' }[m.region];
    const n = H.ri(2, 3);
    for (let i = 0; i < n; i++) S.pickups.push({ type: 'mat', id: core, x: o.x + H.rr(-10, 10), y: o.y, t: 0, vy: -70, z: 0 });
    S.pickups.push({ type: 'gold', x: o.x, y: o.y, n: o.lv * 40, t: 0, vy: -60, z: 0 });
    if (Math.random() < 0.2) PL.dropEquip(IT.gen(o.lv, { legend: H.D.monsters.bosses[H.D.regions.list[m.region].wboss].legend }), o.x, o.y);
  };

  PL.findInteract = function () {
    const S = H.S, pl = S.pl, m = S.map;
    let best = null, bd = 22;
    for (const o of m.objs) {
      if (!o.type || o.type === 'deco' || o.type === 'building' || o.type === 'stairs_up' || o.type === 'stairs_down' || o.type === 'warp' && false) continue;
      if (['chest', 'shrine', 'lighthouse', 'entrance', 'towngate', 'npc', 'spring', 'warp', 'valve', 'roots', 'iceblock', 'boulder', 'bossdoor', 'pedestal', 'door', 'cat'].indexOf(o.type) < 0) continue;
      if (o.type === 'chest' && H.P.chests[o.key]) continue;
      const oy = o.type === 'lighthouse' ? o.y + 10 : o.type === 'entrance' ? o.y + 12 : o.type === 'towngate' ? o.y + 14 : o.type === 'bossdoor' ? o.y + 12 : o.y;
      const dd = H.dist(pl.x, pl.y, o.x, oy) - (o.type === 'lighthouse' || o.type === 'entrance' ? 10 : 0) - (o.reach || 0) + (o.type === 'door' ? 8 : 0);
      if (dd < bd) { bd = dd; best = o; }
    }
    return best;
  };
  PL.interactLabel = function (o) {
    switch (o.type) {
      case 'chest': return '開ける';
      case 'shrine': return '祈る';
      case 'lighthouse': return '灯台';
      case 'entrance': return '入る';
      case 'towngate': return o.name + 'へ';
      case 'npc': return o.label || '話す';
      case 'door': return '入る';
      case 'cat': return 'なでる';
      case 'spring': return '泉';
      case 'warp': return 'ワープ';
      case 'valve': return '弁を回す';
      case 'roots': case 'iceblock': return '焼く';
      case 'boulder': return '調べる';
      case 'bossdoor': return '大扉';
      case 'pedestal': return '台座';
    }
    return '調べる';
  };
  PL.interact = function (o) {
    const S = H.S, P = H.P, m = S.map, d = S.der;
    switch (o.type) {
      case 'chest': PL.openChest(o); break;
      case 'shrine': {
        if (P.shrineUsed[o.key] === P.day) { PL.toast('祠の灯は、今日はもう揺らがない', '#a0a0c0'); break; }
        P.shrineUsed[o.key] = P.day;
        P.hp = Math.min(d.maxHp, P.hp + Math.floor(d.maxHp * 0.2)); P.mp = Math.min(d.maxMp, P.mp + Math.floor(d.maxMp * 0.2));
        H.audio.sfx('heal'); E.ringFx(S.pl.x, S.pl.y - 8, 26, '#fff0a0', 0.5);
        PL.toast('灯台の祠に祈った。HPとMPが20%回復', '#fff0a0');
        break;
      }
      case 'lighthouse': H.Menus.open('lighthouse', { region: o.region }); break;
      case 'entrance': {
        const D = H.D.dungeons.list[o.dungeon];
        if (D.requires && !P.books[D.requires]) { PL.say('封印の門', ['紫の封印が入口を閉ざしている。', H.D.dungeons.books[D.requires].name + 'の力があれば開きそうだ。']); break; }
        H.Menus.open('dungeonEntry', { dungeon: o.dungeon });
        break;
      }
      case 'towngate': // どの地域から入ったかを覚え、街を出るときはその地域へ戻す（ミルハイツは森林と湿地の境）
        P.townFrom = P.townFrom || {}; P.townFrom[o.town] = S.loc.id;
        PL.travel({ kind: 'town', id: o.town }, 'south'); break;
      case 'door': H.audio.sfx('door'); PL.travel({ kind: 'interior', id: o.to }, 'door'); break;
      case 'cat': PL.petCat(o); break;
      case 'npc':
        if (o.wander) { o.talkT = 3; o.tx = null; o.flip = S.pl.x < o.x; o.dir = Math.abs(S.pl.x - o.x) > Math.abs(S.pl.y - o.y) ? 'side' : (S.pl.y < o.y ? 'up' : 'down'); }
        if (o.talk) PL.say(o.name, o.talk);
        else H.Menus.open(o.fac, { town: m.town, npc: o });
        break;
      case 'spring': {
        P.hp = d.maxHp; P.mp = d.maxMp;
        for (const k of ['poison', 'paralyze', 'freeze', 'blind', 'bleed']) delete P.status[k];
        H.audio.sfx('heal'); E.ringFx(S.pl.x, S.pl.y - 8, 30, '#a0f0ff', 0.6);
        H.Menus.open('save', { title: '回復の泉　HP・MPが全快した' });
        break;
      }
      case 'warp': H.Menus.open('warp', { dungeon: m.dungeon }); break;
      case 'valve': {
        if (o.on) break;
        o.on = true; o.spr = 'valve_on';
        const r = o.room;
        for (let y = r.y; y < r.y + r.h; y++) for (let x = r.x; x < r.x + r.w; x++) if (m.special[y * m.w + x] === 2) { m.special[y * m.w + x] = 6; W.redrawTile(m, x, y); }
        H.audio.sfx('splash'); PL.toast('弁を回した。水が引いていく……', '#80d0ff');
        break;
      }
      case 'roots': case 'iceblock': {
        if (P.torch > 0 || P.cons.torch > 0 || P.cons.firebomb > 0) {
          if (!(P.torch > 0) && P.cons.torch > 0) { P.cons.torch--; if (!P.cons.torch) delete P.cons.torch; P.torch = H.D.items.consumables.torch.torch; PL.toast('松明に火をつけた', '#ffc080'); }
          else if (!(P.torch > 0) && P.cons.firebomb > 0) { P.cons.firebomb--; if (!P.cons.firebomb) delete P.cons.firebomb; }
          PL.breakGroup(o);
        } else PL.toast(o.type === 'roots' ? '太い根が道を塞いでいる。火があれば焼けそうだ' : '分厚い氷が道を塞いでいる。火で溶かせそうだ', '#c0c0d0');
        break;
      }
      case 'boulder': {
        if (P.cons.firebomb > 0 || P.torch > 0 || P.cons.torch > 0) {
          if (P.cons.firebomb > 0) { P.cons.firebomb--; if (!P.cons.firebomb) delete P.cons.firebomb; }
          else if (!(P.torch > 0)) { P.cons.torch--; if (!P.cons.torch) delete P.cons.torch; }
          PL.openCave(o);
        } else PL.toast('ふさがれた岩壁だ。松明か火炎瓶で崩せるかもしれない', '#c0c0d0');
        break;
      }
      case 'bossdoor': {
        if (!P.keys[m.dungeon]) { PL.say('大扉', ['重い扉は固く閉ざされている。', '番人の持つ「大扉の鍵」が要りそうだ。']); break; }
        H.audio.sfx('door');
        PL.travel({ kind: 'boss', id: m.dungeon }, 'start');
        break;
      }
      case 'pedestal': {
        if (P.peds[o.key]) break;
        if (!P.read.thunder) { PL.toast('古代の台座。雷の力に反応しそうだ', '#c0c0ff'); break; }
        P.peds[o.key] = true; o.spr = 'pedestal_on';
        E.fx({ type: 'bolt', x: o.x, y: o.y, life: 0.3, col: '#e0e0ff' }); H.audio.sfx('thunder');
        const n = Object.keys(P.peds).length;
        PL.toast(n >= 3 ? '三つの台座が光った……「灯環の底」への道が開いた（今後の拡張）' : '台座が光った（' + n + '/3）', '#d0c0ff');
        break;
      }
    }
  };
  PL.openChest = function (o) {
    const S = H.S, P = H.P;
    if (P.chests[o.key]) return;
    P.chests[o.key] = true;
    o.spr = 'chest_open';
    H.audio.sfx('chest');
    const r = Math.random();
    const lv = Math.round(o.lv || P.lv);
    const luck = S.der.stats.luk;
    if (r < 0.25) PL.dropEquip(IT.gen(lv, { slot: 'weapon', luck, region: S.region }), o.x, o.y + 6);
    else if (r < 0.5) PL.dropEquip(IT.gen(lv, { luck, region: S.region, slot: H.pick(['shield', 'head', 'body', 'arms', 'legs', 'acc']) }), o.x, o.y + 6);
    else if (r < 0.75) { for (let i = 0; i < 3; i++) S.pickups.push({ type: 'mat', id: o.dungeon ? 'mat_dungeon' : H.D.regions.list[S.region].material, x: o.x + H.rr(-8, 8), y: o.y + 6, t: 0, vy: -60, z: 0 }); }
    else S.pickups.push({ type: 'gold', x: o.x, y: o.y + 6, n: 50 + lv * 30, t: 0, vy: -60, z: 0 });
    if (Math.random() < 0.35) { const c = H.pick(['hp_s', 'mp_s', 'torch', 'firebomb', 'hp_m']); S.pickups.push({ type: 'cons', id: c, x: o.x + 6, y: o.y + 6, t: 0, vy: -60, z: 0 }); }
  };

  // ---- 1ティックの更新 --------------------------------------------------------
  PL.update = function (dt) {
    const S = H.S, P = H.P, I = H.input;
    S.frame++;
    // 画面遷移
    if (S.transition) {
      S.fade = Math.min(1, S.fade + dt * 4);
      if (S.fade >= 1) {
        const tr = S.transition; S.transition = null;
        PL.enter(tr.loc, tr.entry, tr.opts);
        if (tr.opts && tr.opts.relight) PL.relight();
      }
      return;
    }
    if (S.fade > 0 && S.fadeDir < 0) S.fade = Math.max(0, S.fade - dt * 3);
    S.der = IT.derive(P);
    if (H.Party) H.Party.applyBuffs(S.der);
    P.playTime += dt;
    PL.updateClock(dt);
    // 彩度
    if (Math.abs(S.sat - S.satTarget) > 0.001) S.sat += Math.sign(S.satTarget - S.sat) * Math.min(Math.abs(S.satTarget - S.sat), dt * 0.65);
    PL.updateSat();
    // 死亡演出
    if (S.dead) {
      S.dead.t += dt;
      updateFx(dt);
      if (S.dead.t > 3.6) PL.revive();
      return;
    }
    if (S.cutscene) { S.cutscene.t += dt; updateTimers(dt); updateFx(dt); PL.updateCam(dt); return; }
    // ヒットストップ
    if (S.slowmo > 0) { S.slowmo -= dt; dt *= 0.3; }
    if (S.hitstop > 0) { S.hitstop -= dt; updateFx(dt * 0.3); return; }
    updateTimers(dt);
    PL.updatePlayer(dt);
    if (H.Party) H.Party.update(dt);
    for (const e of S.enemies) E.updateEnemy(e, dt);
    // 死体の片付け
    for (const e of S.enemies) if (e.dead) e.deathT += dt;
    S.enemies = S.enemies.filter(e => !e.dead || e.deathT < 0.6);
    updateProjs(dt);
    updateHazards(dt);
    updateZones(dt);
    updatePickups(dt);
    updateFx(dt);
    PL.updateEnv(dt);
    PL.updateSpawns(dt);
    PL.updateWarn(dt);
    PL.checkExits();
    if (S.loc.kind === 'arena') PL.checkPit();
    PL.updateCam(dt);
    // 調べられる物
    S.inter = PL.findInteract();
    S.ctx = S.inter && PL.ctxOk() ? S.inter : null;
    if (S.map.walkable) PL.updateTownLife(dt);
  };
  // 近くに敵がいなければ、攻撃ボタンで「話す・開ける」などを行う
  // 体が壁や水に食い込んで動けないときは、近くの空いたタイルへ出す
  PL.stuckAt = function (m, x, y, r) {
    r = r || 5;
    for (const [ox, oy] of [[-r, -r * 0.6], [r, -r * 0.6], [-r, r * 0.4], [r, r * 0.4]]) if (W.blockedPx(m, x + ox, y + oy)) return true;
    return false;
  };
  PL.unstick = function (o, m) {
    if (!PL.stuckAt(m, o.x, o.y, o.r)) return false;
    const sx = Math.floor(o.x / T), sy = Math.floor(o.y / T);
    for (let rad = 0; rad <= 8; rad++) {
      let best = null, bd = 1e9;
      for (let y = sy - rad; y <= sy + rad; y++) for (let x = sx - rad; x <= sx + rad; x++) {
        if (Math.max(Math.abs(x - sx), Math.abs(y - sy)) !== rad || !W.inb(m, x, y)) continue;
        const cx = x * T + 8, cy = y * T + 8;
        if (PL.stuckAt(m, cx, cy, o.r)) continue;
        if (m.exits.some(e => x >= e.x0 && x <= e.x1 && y >= e.y0 && y <= e.y1)) continue;
        const d = Math.hypot(cx - o.x, cy - o.y);
        if (d < bd) { bd = d; best = [cx, cy]; }
      }
      if (best) { o.x = best[0]; o.y = best[1]; return true; }
    }
    return false;
  };
  PL.ctxOk = function () {
    const S = H.S;
    if (S.map.safe) return true;
    for (const e of S.enemies) if (!e.dead && !e.friendly && H.dist(e.x, e.y, S.pl.x, S.pl.y) < 6 * T) return false;
    return true;
  };
  PL.enterChurch = function (town) {
    const t = H.D.towns.list[town];
    if (t && t.church) PL.enter({ kind: 'interior', id: town + ':church' }, 'altar');
    else PL.enter({ kind: 'town', id: town }, 'church');
  };

  // ---- 街の暮らし（歩く住民と野良猫） -------------------------------------
  PL.resetTownLife = function (m) {
    for (const o of m.objs) {
      if (o.type === 'npc' && o.wander) { o.tx = null; o.wait = Math.random() * 2; o.talkT = 0; o.dir = o.dir || 'down'; }
      if (o.type === 'cat') { o.mode = Math.random() < 0.5 ? 'sit' : 'sleep'; o.modeT = 2 + Math.random() * 5; o.tx = null; }
    }
  };
  function lifeMove(o, m, tx, ty, spd, dt) {
    const dx = tx - o.x, dy = ty - o.y, d = Math.hypot(dx, dy);
    if (d < 2) return 'arrived';
    const vx = dx / d * spd * dt, vy = dy / d * spd * dt;
    const pl = H.S.pl;
    const nx = o.x + vx, ny = o.y + vy;
    if (H.dist(nx, ny, pl.x, pl.y) < 12) return 'blocked';
    const ok = (x, y) => !W.blockedPx(m, x - 4, y) && !W.blockedPx(m, x + 4, y) && !W.blockedPx(m, x, y - 3) && !W.blockedPx(m, x, y + 2);
    let moved = false;
    if (ok(nx, o.y)) { o.x = nx; moved = true; }
    if (ok(o.x, ny)) { o.y = ny; moved = true; }
    if (!moved) return 'blocked';
    o.flip = vx < 0;
    o.dir = Math.abs(vx) > Math.abs(vy) ? 'side' : (vy < 0 ? 'up' : 'down');
    return 'moving';
  }
  function pickTarget(o, m, range) {
    const W2 = m.walkable;
    for (let k = 0; k < 12; k++) {
      const [x, y] = W2[Math.floor(Math.random() * W2.length)];
      if (o.area && (x < o.area[0] || y < o.area[1] || x > o.area[2] || y > o.area[3])) continue;
      if (Math.hypot(x * T + 8 - o.x, y * T + 8 - o.y) > range * T) continue;
      return { x: x * T + 8, y: y * T + 10 };
    }
    return null;
  }
  PL.updateTownLife = function (dt) {
    const S = H.S, m = S.map, pl = S.pl;
    if (H.Menus.isOpen()) return;
    for (const o of m.objs) {
      if (o.type === 'npc' && o.wander) {
        o.moving = false;
        if (o.talkT > 0) { o.talkT -= dt; continue; }
        if (H.dist(o.x, o.y, pl.x, pl.y) < 20 && S.inter === o) { o.dir = Math.abs(pl.x - o.x) > Math.abs(pl.y - o.y) ? 'side' : (pl.y < o.y ? 'up' : 'down'); o.flip = pl.x < o.x; continue; }
        if (o.wait > 0) { o.wait -= dt; continue; }
        if (!o.tx) { o.tx = pickTarget(o, m, 9); o.stuck = 0; if (!o.tx) { o.wait = 1; continue; } }
        const r = lifeMove(o, m, o.tx.x, o.tx.y, 22, dt);
        if (r === 'moving') o.moving = true;
        else if (r === 'arrived') { o.tx = null; o.wait = 1.5 + Math.random() * 4; o.dir = 'down'; }
        else { o.stuck += dt; if (o.stuck > 0.6) { o.tx = null; o.wait = 0.5 + Math.random(); } }
      } else if (o.type === 'cat') {
        o.moving = false;
        if (o.happy > 0) o.happy -= dt;
        o.modeT -= dt;
        if (o.mode === 'walk') {
          if (!o.tx) o.tx = pickTarget(o, m, 6);
          const r = o.tx ? lifeMove(o, m, o.tx.x, o.tx.y, 26, dt) : 'arrived';
          if (r === 'moving') { o.moving = true; o.face = o.flip ? -1 : 1; }
          if (r !== 'moving' || o.modeT <= 0) { o.tx = null; o.mode = Math.random() < 0.6 ? 'sit' : 'sleep'; o.modeT = 3 + Math.random() * 7; }
        } else if (o.modeT <= 0) {
          o.mode = Math.random() < 0.7 ? 'walk' : (o.mode === 'sit' ? 'sleep' : 'sit'); o.modeT = 2 + Math.random() * 5;
        }
        // 近づくと起きる・人懐っこく見上げる
        if (o.mode === 'sleep' && H.dist(o.x, o.y, pl.x, pl.y) < 14 && pl.moving) { o.mode = 'sit'; o.modeT = 3; }
      }
    }
  };
  PL.petCat = function (o) {
    const S = H.S;
    o.mode = 'sit'; o.modeT = 4; o.tx = null; o.happy = 1.5; o.face = S.pl.x < o.x ? -1 : 1;
    H.audio.sfx('meow');
    for (let i = 0; i < 4; i++) E.fx({ type: 'heart', x: o.x + H.rr(-5, 5), y: o.y - 12, vy: -18 - Math.random() * 10, life: 1.1 });
    PL.toast(H.pick(['にゃあ。', 'ごろごろ……', 'にゃー♪', '（しっぽがゆらゆら揺れている）', '（目を細めて気持ちよさそうだ）']), '#ffd0e0');
  };

  PL.updateClock = function (dt) {
    const S = H.S, P = H.P;
    const before = P.clock;
    P.clock += dt * 1440 / H.D.balance.dayLength;
    if (P.clock >= 1440) { P.clock -= 1440; P.day++; PL.onNewDay(); }
    const night = P.clock < 360 || P.clock >= 1080;
    if (night !== S.night) {
      S.night = night;
      if (S.map && S.map.kind === 'field') { PL.toast(night ? '夜になった。魔獣が強くなる' : '夜が明けた', night ? '#8090c0' : '#ffe0a0'); PL.updateMusic(); }
    }
    // 天候は6時間ごと
    if (Math.floor(before / 360) !== Math.floor(P.clock / 360) || !S.weatherSet) {
      S.weatherSet = true;
      const reg = S.map && (S.map.region || S.region);
      const R = reg && H.D.regions.list[reg];
      const nw = R ? H.pick(R.weather) : 'clear';
      if (nw !== S.weather && S.map && S.map.kind === 'field' && S.weatherSet) PL.toast('天候：' + H.D.regions.weather[nw].name, '#c0d0e0');
      S.weather = nw;
    }
    if (P.rest > 0) P.rest -= dt;
  };
  PL.onNewDay = function () {
    const P = H.P;
    if (P.dropBag && P.difficulty === 'hard' && P.day - P.dropBag.day >= 3) { P.dropBag = null; PL.toast('落とし袋は灰になって消えた', '#a0a0a0'); }
    P.quests = P.quests.filter(q => q.day === undefined || P.day - q.day <= 2 || q.have >= q.n);
  };

  // ---- 主人公の操作 -----------------------------------------------------------
  PL.updatePlayer = function (dt) {
    const S = H.S, P = H.P, I = H.input, pl = S.pl, d = S.der, B = H.D.balance.player;
    pl.anim += dt;
    if (pl.inv > 0) pl.inv -= dt;
    if (pl.flash > 0) pl.flash -= dt;
    if (pl.counterT > 0) pl.counterT -= dt;
    if (pl.justRolled > 0) pl.justRolled -= dt;
    if (pl.stairCD > 0) pl.stairCD -= dt;
    if (pl.stam === undefined) pl.stam = d.maxSt;
    // 状態異常の時間
    for (const k of ['poison', 'paralyze', 'freeze', 'blind', 'bleed']) if (P.status[k]) {
      P.status[k] -= dt;
      if (k === 'poison') { pl.poisonT = (pl.poisonT || 0) + dt; if (pl.poisonT >= 1) { pl.poisonT -= 1; const v = Math.max(1, Math.floor(d.maxHp * 0.02)); P.hp = Math.max(1, P.hp - v); E.num(pl.x, pl.y - 24, v, '#a0e040', false, true); } }
      if (P.status[k] <= 0) delete P.status[k];
    }
    // 自然回復
    if (!P.status.curse) {
      pl.mpT += dt;
      const per = B.mpRegenSec / (1 + (d.stats.int - 5) * 0.03);
      if (pl.mpT >= per) { pl.mpT = 0; P.mp = Math.min(d.maxMp, P.mp + 1); }
    }
    if (pl.buffs.regen) { const b = pl.buffs.regen; b.t -= dt; b.tick += dt; if (b.tick >= 1) { b.tick -= 1; const v = Math.max(1, Math.floor(d.maxHp * b.pct)); P.hp = Math.min(d.maxHp, P.hp + v); E.num(pl.x, pl.y - 26, '+' + v, '#80ff90', false, true); } if (b.t <= 0) delete pl.buffs.regen; }
    if (pl.stDelay > 0) pl.stDelay -= dt; else if (pl.state !== 'guard' && pl.state !== 'roll') pl.stam = Math.min(d.maxSt, pl.stam + B.stRegen * dt);
    if (P.torch > 0) { P.torch -= dt * (S.weather === 'rain' ? 2 : 1); if (P.torch <= 0) { P.torch = 0; PL.toast('松明が燃え尽きた', '#ffa060'); } }
    P.hp = Math.min(P.hp, d.maxHp); P.mp = Math.min(P.mp, d.maxMp);
    // ノックバック
    if (Math.abs(pl.kbx) + Math.abs(pl.kby) > 1) {
      pl.hitWallX = pl.hitWallY = false;
      E.moveWithCollide(pl, pl.kbx * dt, pl.kby * dt);
      if ((pl.hitWallX || pl.hitWallY) && Math.hypot(pl.kbx, pl.kby) > 120) { // 壁に叩きつけ
        const v = Math.max(1, Math.floor(d.maxHp * 0.05)); P.hp = Math.max(0, P.hp - v); E.num(pl.x, pl.y - 24, v, '#ff6060', false, true); E.shake(3, 0.15);
        pl.kbx = pl.kby = 0; if (P.hp <= 0) { PL.playerDie(); return; }
      }
      pl.kbx *= 0.8; pl.kby *= 0.8;
    }
    // 引き寄せ
    if (S.pull) {
      S.pull.t -= dt;
      const src = S.pull.src;
      if (src.dead || S.pull.t <= 0) S.pull = null;
      else if (pl.state !== 'roll') { const a = Math.atan2(src.y - pl.y, src.x - pl.x); E.moveWithCollide(pl, Math.cos(a) * S.pull.str * dt, Math.sin(a) * S.pull.str * dt); }
    }
    // 灰の翼：押し返す
    for (const e of S.enemies) if (e.wings > 0 && !e.dead) {
      const dd = H.dist(pl.x, pl.y, e.x, e.y);
      if (dd < 4 * T) { const a = Math.atan2(pl.y - e.y, pl.x - e.x); E.moveWithCollide(pl, Math.cos(a) * 120 * dt, Math.sin(a) * 120 * dt); }
      if (S.lock === e) S.lock = null;
    }
    if (pl.state === 'dead') return;
    if (S.frame % 20 === 0 && pl.state !== 'roll') PL.unstick(pl, S.map);
    I.tickBuf(dt);
    const frozen = P.status.paralyze || P.status.freeze;
    let mx = I.mx, my = I.my, mag = I.mag;
    if (frozen || S.cutscene) { mx = my = mag = 0; }
    const walking = mag > 0 && mag < 0.55;
    pl.walking = walking;
    pl.moving = mag > 0.05;
    // ロックオン
    if (I.p('lock')) {
      if (S.lock && I.st.lock.t < 0.3) {
        const list = S.enemies.filter(e => !e.dead && e !== S.lock && H.dist(pl.x, pl.y, e.x, e.y) < B.lockRange * T).sort((a, b) => H.dist(pl.x, pl.y, a.x, a.y) - H.dist(pl.x, pl.y, b.x, b.y));
        S.lock = list[0] || null;
      } else S.lock = C.nearestEnemy(pl.x, pl.y, B.lockRange * T);
    }
    if (I.h('lock') && I.st.lock.t > 0.6) S.lock = null;
    if (S.lock && (S.lock.dead || H.dist(pl.x, pl.y, S.lock.x, S.lock.y) > B.lockRange * T)) S.lock = null;
    // 攻撃の向き：注目中はその敵、いなければ間合いの近くにいる敵へ自動で振り向く（背中側でも）
    const atkAng = () => {
      if (S.lock) return Math.atan2(S.lock.y - pl.y, S.lock.x - pl.x);
      const W = H.D.items.weapons[d.wtype || 'sword'];
      const range = (W.range + 2) * T;
      let best = null, bs = 1e9;
      const want = mag > 0.1 ? Math.atan2(my, mx) : null;
      for (const e of S.enemies) {
        if (e.dead || e.invisible > 0) continue;
        const dd = H.dist(pl.x, pl.y, e.x, e.y) - e.r;
        if (dd > range) continue;
        // 入力方向にいる敵を少し優先
        const sc = dd + (want !== null ? Math.abs(H.angDiff(want, Math.atan2(e.y - pl.y, e.x - pl.x))) * 8 : 0);
        if (sc < bs) { bs = sc; best = e; }
      }
      pl.atkTgt = best;
      if (best) return Math.atan2(best.y - pl.y, best.x - pl.x);
      return mag > 0.1 ? Math.atan2(my, mx) : pl.face;
    };
    // 攻撃の1振りを始める。相手がいれば間合いまで踏み込む
    const beginSwing = () => {
      const W = H.D.items.weapons[d.wtype || 'sword'], last = pl.combo === 2;
      pl.atkTgt = null;
      pl.face = atkAng(); if (S.lock) pl.atkTgt = S.lock;
      pl.state = 'attack'; pl.st = 0; pl.swung = false;
      const sw = H.Sw.start(pl, { wt: d.wtype || 'sword', face: pl.face, step: pl.combo, dur: 1 / (d.atkSpd * W.spd * H.Sw.RATE), hold: last ? B.comboEndLag : 0, range: W.range * T + 4, col: d.elem ? C.ELEMCOL[d.elem] : null });
      const e = pl.atkTgt, gap = e ? H.dist(pl.x, pl.y, e.x, e.y) - e.r - 11 : 99;
      const step = d.wtype === 'bow' ? -2 : Math.max(0, Math.min(gap, e ? (last ? 24 : 15) : (last ? 11 : 6)));
      pl.lungeV = step / sw.strike; pl.lunged = false;
      S.combatT = 3;
    };
    const aimAng = () => S.lock ? Math.atan2(S.lock.y - pl.y, S.lock.x - pl.x) : (mag > 0.1 ? Math.atan2(my, mx) : pl.face);
    // 速度
    let spd = B.speed * T * (1 + d.spd / 100);
    if (walking) spd *= B.walkMul / 0.45 * 0.45;
    if (pl.stam <= 0.5 && pl.exhausted) spd *= B.exhaustedMul;
    if (P.status.poison) spd *= 0.9;
    if (S.weather === 'sandstorm' && S.map.kind === 'field') spd *= 0.8;
    const sp = W.specialAt(S.map, pl.x, pl.y);
    if (sp === 2) spd *= 0.5;
    if (pl.stam <= 0) pl.exhausted = true; else if (pl.stam > 30) pl.exhausted = false;
    const can = (pl.state === 'idle' || pl.state === 'move') && !frozen;
    // 入力 → 行動
    const lead = H.Party.leader();
    if (I.p('turn') && !frozen && (pl.state === 'idle' || pl.state === 'move') && pl.useT <= 0) { I.consume('turn'); H.Party.turn(); }
    if (can && pl.useT <= 0) {
      if (I.b('roll') && pl.stam > 0) {
        I.consume('roll');
        pl.state = 'roll'; pl.st = 0;
        pl.rollDir = mag > 0.1 ? Math.atan2(my, mx) : pl.face + Math.PI;
        pl.stam -= B.roll.st; pl.stDelay = B.stDelay; pl.inv = B.roll.iframe; pl.dodgeShown = false;
        H.audio.sfx('roll'); pl.sw = null; H.Sw.dust(pl.x, pl.y, 7, 45);
      } else if (I.h('guard') && lead === 'hero' && P.equip.shield && !d.twoHand) {
        pl.state = 'guard'; pl.guardT = 0; pl.sw = null; pl.face = aimAng();
      } else if (I.b('attack') && S.ctx) {
        I.consume('attack'); PL.interact(S.ctx);
      } else if (I.b('attack') && lead !== 'hero') {
        I.consume('attack'); pl.face = atkAng(); H.Party.basicAttack();
      } else if (I.b('attack')) {
        I.consume('attack');
        if (pl.comboT <= 0) pl.combo = 0;
        beginSwing();
      } else {
        for (let i = 0; i < 3; i++) if (I.b('m' + (i + 1))) { I.consume('m' + (i + 1)); pl.face = atkAng(); H.Party.useSkill(i); break; }
        for (let i = 0; i < 4; i++) if (I.b('i' + (i + 1))) {
          I.consume('i' + (i + 1));
          if (P.shortcuts[i]) PL.useItem(P.shortcuts[i]); else { H.audio.sfx('error'); PL.toast('この枠にはアイテムが登録されていない', '#c0b0a0'); }
          break;
        }
      }
    } else if (pl.useT > 0) {
      // 使用中に別のアイテムを押したら知らせる（入力は捨てる）
      for (let i = 0; i < 4; i++) if (I.p('i' + (i + 1))) { I.consume('i' + (i + 1)); PL.toast('アイテムを使用中……', '#c0ffc0'); }
    }
    if (I.p('act') && can && S.inter) { PL.interact(S.inter); I.consume('act'); }
    if (I.p('menu') && !S.cutscene) { H.Menus.open('main'); return; }
    if (I.p('map') && !S.cutscene) { H.Menus.open('map'); return; }
    if (pl.comboT > 0) pl.comboT -= dt;
    // アイテム使用中
    if (pl.useT > 0) { pl.useT -= dt; spd *= 0.4; if (pl.useT <= 0) { PL.finishUse(pl.useItem); pl.useItem = null; } }
    let vx = 0, vy = 0;
    H.Sw.tick(pl, dt);
    if (pl.sw && (pl.state === 'hurt' || pl.state === 'stagger' || pl.state === 'dead')) pl.sw = null;
    // 戦いの構え：近くに気付いた敵がいるあいだと、攻撃してからしばらく
    if (S.combatT > 0) S.combatT -= dt;
    if (S.frame % 10 === 0 && S.enemies.some(e => !e.dead && (e.state === 'chase' || e.cur) && H.dist(pl.x, pl.y, e.x, e.y) < 9 * T)) S.combatT = Math.max(S.combatT || 0, 1.2);
    const atkSpd = d.atkSpd * H.D.items.weapons[d.wtype || 'sword'].spd * H.Sw.RATE;
    switch (pl.state) {
      case 'idle': case 'move': {
        if (mag > 0.05) {
          vx = mx * spd * (walking ? 0.45 / 0.45 : 1) * (walking ? B.walkMul : 1); vy = my * spd * (walking ? B.walkMul : 1);
          if (!S.lock) pl.face = Math.atan2(my, mx);
          else pl.face = aimAng();
          pl.state = 'move';
          pl.stepT += dt; if (pl.stepT > (walking ? 0.5 : 0.3)) { pl.stepT = 0; if (S.map.kind !== 'town') H.audio.sfx('step', 0.6); if (!walking && sp !== 2) E.fx({ type: 'smoke', x: pl.x - mx * 5 - 1, y: pl.y - 1, vx: -mx * 10, vy: -8, life: 0.3, col: 'rgba(216,204,176,0.8)', size: 2 }); }
        } else pl.state = 'idle';
        break;
      }
      case 'attack': {
        pl.st += dt;
        const dur = 1 / atkSpd, sw = pl.sw;
        // 振り始めで踏み込む
        if (sw && sw.t >= sw.wind && sw.t < sw.wind + sw.strike) {
          vx = Math.cos(pl.face) * pl.lungeV; vy = Math.sin(pl.face) * pl.lungeV;
          if (!pl.lunged) { pl.lunged = true; if (pl.lungeV > 60) H.Sw.dust(pl.x - Math.cos(pl.face) * 5, pl.y, sw.big ? 6 : 3, 30); }
        }
        if (!pl.swung && (!sw || sw.t >= sw.hitT)) {
          pl.swung = true;
          C.weaponSwing('light', B.combo[pl.combo], pl.combo === 2);
        }
        const endLag = pl.combo === 2 ? B.comboEndLag : 0;
        if (pl.swung && pl.st >= dur * 0.55 && I.b('attack') && pl.combo < 2) { // 次の段（早めに押しても受け付ける）
          I.consume('attack');
          pl.combo++; beginSwing();
        } else if (pl.st >= dur + endLag) {
          if (pl.combo === 2 && d.skills.includes('連撃') && !pl.extra) { pl.extra = true; H.Sw.start(pl, { wt: d.wtype, face: pl.face, step: 1, dur: 0.34, windT: 0.03, range: H.D.items.weapons[d.wtype].range * T + 4, col: d.elem ? C.ELEMCOL[d.elem] : null }); C.weaponSwing('light', 0.4); }
          pl.extra = false;
          pl.comboT = pl.combo < 2 ? B.comboWindow : 0;
          if (pl.combo < 2) pl.combo++; else pl.combo = 0;
          pl.state = 'idle';
        }
        if (I.b('roll') && pl.stam > 0 && pl.st > dur * 0.3) { pl.state = 'idle'; pl.sw = null; } // 次のティックで回避へ
        break;
      }
      case 'heavy_charge': {
        pl.charge += dt; pl.face = atkAng();
        vx = mx * spd * 0.25; vy = my * spd * 0.25;
        if (S.frame % 6 === 0 && pl.charge > 0.3) E.fx({ x: pl.x + H.rr(-8, 8), y: pl.y - H.rr(0, 20), vy: -30, life: 0.4, col: pl.charge >= B.heavy.charge2 ? '#ffe060' : pl.charge >= B.heavy.charge1 ? '#ffffff' : '#a0a0ff', add: true });
        if (!I.h('heavy')) {
          const ch = pl.charge;
          const mult = ch >= B.heavy.charge2 ? B.heavy.mul2 : ch >= B.heavy.charge1 ? B.heavy.mul1 : B.heavy.mul;
          pl.stam -= B.heavy.st; pl.stDelay = B.stDelay;
          C.weaponSwing(ch >= B.heavy.charge1 ? 'charged' : 'heavy', mult);
          if (ch >= B.heavy.charge2) { E.shake(3, 0.15); E.ringFx(pl.x, pl.y - 6, 30, '#ffe080', 0.3); }
          pl.state = 'heavy'; pl.st = 0;
          vx = Math.cos(pl.face) * 80; vy = Math.sin(pl.face) * 80;
        }
        break;
      }
      case 'heavy': pl.st += dt; if (pl.st < 0.1) { vx = Math.cos(pl.face) * 60; vy = Math.sin(pl.face) * 60; } if (pl.st > 0.45 / Math.max(0.8, atkSpd / H.D.items.weapons[d.wtype || 'sword'].spd)) pl.state = 'idle'; break;
      case 'roll': {
        pl.st += dt;
        if (S.frame % 3 === 0 && pl.st < B.roll.time) { const ld = H.Party.leader(); E.fx({ type: 'ghost', x: pl.x, y: pl.y, name: ld === 'hero' ? 'pl_roll' : 'ally_roll_' + ld, fr: Math.floor(pl.st / 0.08), life: 0.22, col: '#a0c8ff' }); }
        const dist = B.roll.dist * T * d.rollMul;
        const v = dist / B.roll.time;
        if (pl.st < B.roll.time) { vx = Math.cos(pl.rollDir) * v; vy = Math.sin(pl.rollDir) * v; }
        if (pl.st >= B.roll.time + 0.08) { pl.state = 'idle'; pl.justRolled = 0.5; }
        break;
      }
      case 'guard': {
        pl.guardT += dt; pl.face = aimAng();
        vx = mx * spd * 0.35; vy = my * spd * 0.35;
        if (!I.h('guard')) pl.state = 'idle';
        if (I.b('roll') && pl.stam > 0) pl.state = 'idle';
        break;
      }
      case 'cast': {
        pl.castT -= dt;
        vx = mx * spd * 0.2; vy = my * spd * 0.2;
        if (S.frame % 3 === 0) { const ec = H.Party.skillCol(pl.castSpell); const a = Math.random() * 6.28; E.fx({ x: pl.x + Math.cos(a) * 14, y: pl.y - 10 + Math.sin(a) * 8, vx: -Math.cos(a) * 30, vy: -Math.sin(a) * 20, life: 0.4, col: ec, add: true }); }
        if (pl.castT <= 0) { pl.face = atkAng(); H.Party.castSkill(pl.castSpell); pl.state = 'idle'; pl.castSpell = null; }
        break;
      }
      case 'hurt': pl.hurtT -= dt; if (pl.hurtT <= 0) pl.state = 'idle'; break;
      case 'stagger': pl.stagger -= dt; if (pl.stagger <= 0) pl.state = 'idle'; break;
    }
    // 床の効果
    if (sp === 3 || sp === 4) { vx += (sp === 3 ? 1 : -1) * 55; }
    if (sp === 5) { // 滑る
      pl.slideVx = H.lerp(pl.slideVx, vx, dt * 2.2); pl.slideVy = H.lerp(pl.slideVy, vy, dt * 2.2);
      vx = pl.slideVx; vy = pl.slideVy;
    } else { pl.slideVx = vx; pl.slideVy = vy; }
    pl.vx = vx; pl.vy = vy;
    if (vx || vy) E.moveWithCollide(pl, vx * dt, vy * dt);
    pl.facing = E.faceName(pl.face);
    pl.flip = Math.cos(pl.face) < 0;
    // 草むら
    S.inGrass = S.map.objs.some(o => o.grass && Math.abs(o.x - pl.x) < 8 && Math.abs(o.y - pl.y) < 10);
    // 落とし袋に近い
  };
  PL.tryCast = function (id) {
    const S = H.S, P = H.P, pl = S.pl;
    if (!id) { H.audio.sfx('error'); PL.toast('魔法スロットが空いている（メニュー→魔法で登録）', '#a0a0c0'); return; }
    const sp = H.D.magic.list[id];
    S.cds = S.cds || {};
    if ((S.cds[id] || 0) > 0) { H.audio.sfx('error'); return; }
    const mp = IT.spellMp(P, id);
    if (P.mp < mp) { H.audio.sfx('error'); E.num(pl.x, pl.y - 30, 'MPが足りない', '#8090ff', false, true); return; }
    P.mp -= mp;
    S.cds[id] = sp.cd;
    pl.state = 'cast'; pl.castT = sp.cast; pl.castSpell = id;
    H.audio.sfx('cast');
  };

  // ---- 弾・予兆・領域 --------------------------------------------------------
  function updateProjs(dt) {
    const S = H.S, pl = S.pl, m = S.map;
    for (const p of S.projs) {
      p.t += dt;
      if (p.homing) {
        const tgt = C.nearestEnemy(p.x, p.y, 200);
        if (tgt) { const a = Math.atan2(tgt.y - 8 - p.y, tgt.x - p.x), cur = Math.atan2(p.vy, p.vx); const na = cur + H.clamp(H.angDiff(cur, a), -6 * dt, 6 * dt); const s = Math.min(220, Math.hypot(p.vx, p.vy) + 200 * dt); p.vx = Math.cos(na) * s; p.vy = Math.sin(na) * s; }
        if (p.ally) H.Vfx.trail(p); else if (S.frame % 2 === 0) E.fx({ x: p.x, y: p.y, vy: -15, life: 0.3, col: '#ffb040', size: 2, add: true });
      }
      p.x += p.vx * dt; p.y += p.vy * dt;
      if (p.bomb && p.t >= p.life) { PL.bomb(p.x, p.y + 10); p.dead = true; continue; }
      if (p.t > p.life) { p.dead = true; continue; }
      const tx = Math.floor(p.x / T), ty = Math.floor((p.y + 8) / T);
      if (W.solidAt(m, tx, ty) === 1 || W.solidAt(m, tx, ty) === 3) {
        if (p.fire && W.solidAt(m, tx, ty) === 3) PL.hitBreakables(p.x, p.y + 8, 12, 'fire');
        if (p.bomb) PL.bomb(p.x, p.y + 8);
        p.dead = true; if (p.ally) H.Vfx.projHit(p, p.x, p.y); else E.burst(p.x, p.y, p.col, 4, 40); continue;
      }
      if (p.enemy) {
        if (H.dist(p.x, p.y + 8, pl.x, pl.y) < pl.r + p.r + 2) { C.enemyHitsPlayer(p.src, p.atk, p.x - p.vx * 0.05, p.y - p.vy * 0.05); p.dead = true; E.burst(p.x, p.y, p.col, 6, 60); }
      } else if (p.mine) {
        for (const e of S.enemies) {
          if (e.dead || p.hit.has(e) || e.invisible > 0) continue;
          if (H.dist(p.x, p.y + 8, e.x, e.y) < e.r + p.r + 3) {
            if (p.bomb) { PL.bomb(p.x, p.y + 8); p.dead = true; break; }
            if (p.ally) { H.Party.allyHit(e, p.mult, p.elem, { col: p.col, kb: 0.3, who: p.who }); H.Vfx.projHit(p, e.x, e.y - e.h * 0.45); }
            else if (p.magic) C.playerHit(e, p.spell.pow, { magic: true, elem: p.spell.elem, kb: 0.3 });
            else {
              let mult = p.mult;
              const dd = H.dist(p.sx, p.sy, e.x, e.y) / T;
              if (dd < 1.5) mult *= 0.5;
              else if (!S.der.skills.includes('遠矢')) mult *= H.clamp(1.1 - dd * 0.04, 0.6, 1);
              C.playerHit(e, mult, { critBonus: p.crit, kb: 0.4 });
            }
            p.hit.add(e);
            if (!p.pierce) { p.dead = true; break; }
          }
        }
      }
    }
    S.projs = S.projs.filter(p => !p.dead);
    // 輪
    for (const r of S.rings) {
      r.r += r.spd * dt;
      if (!r.hit) {
        const dd = H.dist(r.x, r.y, pl.x, pl.y);
        if (Math.abs(dd - r.r) < 7) { r.hit = true; C.enemyHitsPlayer(r.src, r.atk, r.x, r.y); }
      }
    }
    S.rings = S.rings.filter(r => r.r < r.max);
  }
  function updateHazards(dt) {
    const S = H.S;
    for (const z of S.hazards) {
      if (z.follow) {
        if (z.follow.dead || (z.follow.cur !== z.atk && !z.follow.dash && z.t > 0.05) || z.follow.stun > 0 || z.follow.st.freeze || z.follow.st.paralyze) { z.dead = true; continue; }
        z.x = z.follow.x; z.y = z.follow.y; if (z.shape !== 'line') z.ang = z.follow.face; else if (z.t > 0.25) z.ang = z.follow.face;
      }
      z.t -= dt;
      if (z.t <= 0) { z.dead = true; C.resolveHazard(z); }
    }
    S.hazards = S.hazards.filter(z => !z.dead);
  }
  function updateZones(dt) {
    const S = H.S, P = H.P, pl = S.pl;
    S.sanctuaryOn = false;
    for (const z of S.zonesFx) {
      z.t -= dt; z.tick += dt;
      if (z.kind === 'sanctuary' && H.dist(z.x, z.y, pl.x, pl.y) < z.r) S.sanctuaryOn = true;
      if (z.tick >= 1) {
        z.tick -= 1;
        if (z.kind === 'poison') {
          for (const e of S.enemies) if (!e.dead && H.dist(z.x, z.y, e.x, e.y) < z.r + e.r) { C.playerHit(e, z.sp.dot, { magic: true, elem: 'poison', noStop: true, noCrit: true }); e.st.defdown = { t: 10, v: -0.2 }; }
        } else if (z.kind === 'sanctuary' && H.dist(z.x, z.y, pl.x, pl.y) < z.r) {
          const v = Math.max(1, Math.floor(S.der.maxHp * z.sp.pct)); P.hp = Math.min(S.der.maxHp, P.hp + v); E.num(pl.x, pl.y - 26, '+' + v, '#fff0a0', false, true);
          for (const k of ['poison', 'paralyze', 'freeze', 'blind', 'bleed']) delete P.status[k];
        }
      }
    }
    S.zonesFx = S.zonesFx.filter(z => z.t > 0);
    if (S.cds) for (const k in S.cds) if (S.cds[k] > 0) S.cds[k] -= dt;
    if (S.turnCD > 0) S.turnCD -= dt;
  }
  function updatePickups(dt) {
    const S = H.S, P = H.P, pl = S.pl;
    for (const p of S.pickups) {
      p.t += dt;
      if (p.vy !== undefined) { p.z = (p.z || 0) + p.vy * dt; p.vy += 260 * dt; if (p.z > 0) { p.z = 0; p.vy = undefined; } if (p.vx) p.x += p.vx * dt; }
      if (p.t < 0.4) continue;
      const dd = H.dist(p.x, p.y, pl.x, pl.y);
      if (p.type === 'gold' && dd < 40) { const a = Math.atan2(pl.y - p.y, pl.x - p.x); p.x += Math.cos(a) * 160 * dt; p.y += Math.sin(a) * 160 * dt; }
      if (dd > 12) continue;
      switch (p.type) {
        case 'gold': P.gold += p.n; E.num(p.x, p.y - 12, '+' + p.n + 'G', '#ffe060', false, true); H.audio.sfx('coin'); break;
        case 'mat': IT.addMat(P, p.id); PL.toast(H.D.items.materials[p.id].name + 'を拾った', '#c0e0c0'); H.audio.sfx('pickup'); break;
        case 'cons': IT.addCons(P, p.id); PL.toast(H.D.items.consumables[p.id].name + 'を拾った', '#c0e0c0'); H.audio.sfx('pickup'); break;
        case 'equip': {
          if (!IT.addEquip(P, p.item)) { if (!p.warned) { PL.toast('持ち物がいっぱいだ', '#ff9090'); p.warned = true; } continue; }
          const it = p.item;
          PL.toast(IT.title(it) + 'を拾った　' + IT.diffText(P, it), IT.color(it));
          H.audio.sfx('pickup');
          break;
        }
        case 'bag': P.gold += p.gold; P.dropBag = null; PL.toast('落とし袋を拾った　+' + H.fmt(p.gold) + 'G', '#ffe060'); H.audio.sfx('coin'); break;
      }
      p.dead = true;
    }
    S.pickups = S.pickups.filter(p => !p.dead);
  }
  function updateFx(dt) {
    const S = H.S;
    for (const f of S.fx) {
      f.t += dt;
      if (f.follow) { f.x = f.follow.x; f.y = f.follow.y - (f.type === 'charge' ? f.follow.h * 0.5 : 0); }
      f.x += f.vx * dt; f.y += f.vy * dt; f.vy += f.grav * dt;
      if (f.type === 'smoke') { f.vx *= 0.95; f.vy *= 0.95; }
    }
    S.fx = S.fx.filter(f => f.t < f.life);
    for (const n of S.nums) { n.t += dt; n.y -= (n.t < 0.2 ? 50 : 14) * dt; n.x += n.vx * dt; }
    S.nums = S.nums.filter(n => n.t < (n.big ? 1.5 : 1.0));
    for (const t of S.toasts) t.t += dt;
    S.toasts = S.toasts.filter(t => t.t < 3.5);
    for (const b of S.bossCalls) b.t += dt;
    S.bossCalls = S.bossCalls.filter(b => b.t < 1.6);
    if (S.banner) { S.banner.t += dt; if (S.banner.t > 3) S.banner = null; }
    if (S.shake.t > 0) S.shake.t -= dt;
    if (S.redFlash > 0) S.redFlash -= dt;
  }
  function updateTimers(dt) {
    const S = H.S;
    for (const t of S.timers) { t.t -= dt; if (t.t <= 0 && !t.done) { t.done = true; t.fn(); } }
    S.timers = S.timers.filter(t => !t.done);
  }

  // ---- 環境 -------------------------------------------------------------------
  PL.updateEnv = function (dt) {
    const S = H.S, P = H.P, pl = S.pl, m = S.map, d = S.der;
    const et = S.envT;
    // 吹雪：屋外で30秒ごとにHP−2（灯台の近くは除く）
    if (m.kind === 'field' && S.weather === 'blizzard') {
      const lh = m.objs.find(o => o.type === 'lighthouse');
      const nearSafe = lh && H.dist(lh.x, lh.y, pl.x, pl.y) < 6 * T || pl.x < 10 * T;
      et.bl = (et.bl || 0) + dt;
      if (et.bl >= 30) { et.bl = 0; if (!nearSafe) { P.hp = Math.max(1, P.hp - 2); E.num(pl.x, pl.y - 24, 2, '#c0e0ff', false, true); } }
    }
    // 降灰：5秒ごとにMP−1（灯台の光の範囲では減らない）
    if (m.kind === 'field' && m.region === 'ash') {
      const lh = m.objs.find(o => o.type === 'lighthouse');
      const safe = (P.lit.ash && lh && H.dist(lh.x, lh.y, pl.x, pl.y) < 10 * T) || m.objs.some(o => o.type === 'shrine' && H.dist(o.x, o.y, pl.x, pl.y) < 3 * T);
      et.ash = (et.ash || 0) + dt;
      if (et.ash >= 5) { et.ash = 0; if (!safe && P.mp > 0 && Math.random() > d.ashguard / 100) { P.mp -= 1; H.audio.sfx('ash', 0.5); } }
    }
    // 雷柱の床
    if (m.special.some && m.dungeon && H.D.dungeons.list[m.dungeon].gimmick === 'bolts') {
      et.bolt = (et.bolt || 0) + dt;
      const cyc = 3.2;
      const ph = et.bolt % cyc;
      S.boltWarn = ph > cyc - 1.0;
      if (et.boltPrev !== undefined && et.boltPrev < cyc - 0.05 && ph >= cyc - 0.05 || (et.boltPrev > ph && et.boltPrev > cyc - 0.2)) {
        if (W.specialAt(m, pl.x, pl.y) === 1 && pl.inv <= 0) C.damagePlayer(Math.max(1, Math.floor(d.maxHp * 0.12)), { st: 'paralyze', stc: 0.5 });
        S.boltFlash = 0.15; H.audio.sfx('thunder', 0.35);
      }
      et.boltPrev = ph;
      if (S.boltFlash > 0) S.boltFlash -= dt;
    }
    // 灰の風
    if (m.ashwind) {
      et.wind = (et.wind || 0) + dt;
      const cyc = 9;
      const ph = et.wind % cyc;
      S.windWarn = ph > cyc - 4.5 && ph < cyc - 3;
      S.windOn = ph >= cyc - 3;
      if (S.windOn) {
        et.windTick = (et.windTick || 0) + dt;
        const shaded = (m.objs.some(o => o.type === 'lightpillar' && !o.gone && H.dist(o.x, o.y, pl.x, pl.y) < 2.2 * T));
        if (et.windTick > 0.5) { et.windTick = 0; if (!shaded) { const v = Math.max(1, Math.round(2 * (1 - d.ashguard / 100))); P.mp = Math.max(0, P.mp - v); if (P.mp <= 0) C.damagePlayer(Math.max(1, Math.floor(d.maxHp * 0.03)), null); } }
      }
    }
    // 地下廟：松明が消えると亡霊
    if (m.needTorch && !(P.torch > 0)) {
      et.ghost = (et.ghost || 0) + dt;
      if (et.ghost > 12) { et.ghost = 0; const a = Math.random() * 6.28; PL.spawnEnemy('sandwraith', H.D.dungeons.list[m.dungeon].lv[0], pl.x + Math.cos(a) * 90, pl.y + Math.sin(a) * 60, { dungeon: true, state: 'chase', summoned: true }); PL.toast('暗闇から亡霊が寄ってきた……', '#c0a080'); }
    }
    // 階段は踏むと移動
    if (pl.stairCD <= 0) for (const o of m.objs) {
      if ((o.type === 'stairs_down' || o.type === 'stairs_up') && Math.abs(pl.x - o.x) < 7 && Math.abs(pl.y - (o.y - 8)) < 7) {
        pl.stairCD = 1;
        if (o.type === 'stairs_down') PL.travel({ kind: 'dungeon', id: m.dungeon, floor: m.floor + 1 }, 'up');
        else if (m.floor <= 1) PL.travel({ kind: 'field', id: H.D.dungeons.list[m.dungeon].region }, 'dungeon');
        else PL.travel({ kind: 'dungeon', id: m.dungeon, floor: m.floor - 1 }, 'down');
        H.audio.sfx('step');
      }
    }
  };
  PL.updateSpawns = function (dt) {
    const S = H.S;
    if (S.map.kind !== 'field') return;
    S.spawnT += dt;
    if (S.spawnT > 8) { S.spawnT = 0; PL.spawnField(false); }
  };
  PL.updateWarn = function (dt) {
    const S = H.S, pl = S.pl, b = S.wboss;
    if (!b || b.dead) { if (S.warn) { S.warn = null; PL.updateMusic(); } return; }
    const dd = H.dist(pl.x, pl.y, b.x, b.y);
    if (S.boss === b) {
      if (dd > 22 * T) { S.boss = null; S.lock = null; b.state = 'wander'; PL.toast('徘徊中ボスから逃れた', '#c0c0ff'); PL.updateMusic(); }
      S.warn = null;
      return;
    }
    const was = !!S.warn;
    if (dd < 18 * T) {
      S.warn = { ang: Math.atan2(b.y - pl.y, b.x - pl.x), d: dd };
      S.warnBeep = (S.warnBeep || 0) - dt;
      if (S.warnBeep <= 0) { H.audio.sfx('warn'); S.warnBeep = H.lerp(0.3, 0.8, H.clamp((dd - 6 * T) / (12 * T), 0, 1)); }
      if (!was) { PL.toast('⚠ 強大な気配が近づいている……', '#ff7060'); S.camPeek = { ang: S.warn.ang, t: 0.5 }; }
    } else S.warn = null;
    if (was !== !!S.warn) PL.updateMusic();
  };
  PL.checkExits = function () {
    const S = H.S, pl = S.pl, m = S.map;
    const tx = Math.floor(pl.x / T), ty = Math.floor(pl.y / T);
    for (const ex of m.exits) {
      if (tx >= ex.x0 - 0 && tx <= ex.x1 && ty >= ex.y0 && ty <= ex.y1) {
        if (S.boss && !S.boss.dead && S.boss.tier !== 'wander') return;
        if (ex.to.startsWith('field:')) {
          let rid = ex.to.slice(6);
          const from = m.kind === 'town' && H.P.townFrom && H.P.townFrom[m.town];
          if (from && H.D.regions.list[from] && H.D.regions.list[from].town === m.town) rid = from;
          PL.travel({ kind: 'field', id: rid }, ex.entry);
        }
        else if (ex.to.startsWith('town:')) PL.travel({ kind: 'town', id: ex.to.slice(5) }, ex.entry);
        else if (ex.to.startsWith('interior:')) { H.audio.sfx('door'); PL.travel({ kind: 'interior', id: ex.to.slice(9) }, ex.entry); }
        else PL.travel({ kind: 'field', id: ex.to }, ex.entry);
        return;
      }
    }
  };
  PL.clampCam = function () {
    const S = H.S, m = S.map;
    S.cam.x = H.clamp(S.cam.x, 0, Math.max(0, m.w * T - H.W));
    S.cam.y = H.clamp(S.cam.y, 0, Math.max(0, m.h * T - H.H));
    if (m.w * T < H.W) S.cam.x = (m.w * T - H.W) / 2;
    if (m.h * T < H.H) S.cam.y = (m.h * T - H.H) / 2;
  };
  PL.updateCam = function (dt) {
    const S = H.S, pl = S.pl;
    let tx = pl.x - H.W / 2 + Math.cos(pl.face) * (pl.moving ? 18 : 6), ty = pl.y - 10 - H.H / 2 + Math.sin(pl.face) * (pl.moving ? 12 : 4);
    if (S.boss && !S.boss.dead) { tx = H.lerp(tx, S.boss.x - H.W / 2, 0.4); ty = H.lerp(ty, S.boss.y - S.boss.h * 0.5 - H.H / 2, 0.45); }
    if (S.camPeek && S.camPeek.t > 0) { S.camPeek.t -= dt; tx += Math.cos(S.camPeek.ang) * 40; ty += Math.sin(S.camPeek.ang) * 30; }
    if (S.cutscene && S.cutscene.type === 'relight') { const lh = S.map.objs.find(o => o.type === 'lighthouse'); if (lh) { tx = lh.x - H.W / 2; ty = lh.y - 50 - H.H / 2; } }
    const k = 1 - Math.exp(-dt / 0.15);
    S.cam.x += (tx - S.cam.x) * k; S.cam.y += (ty - S.cam.y) * k;
    PL.clampCam();
  };

  // ---- エンディング ----------------------------------------------------------
  PL.startEnding = function () {
    const P = H.P;
    P.ending = true; P.books.void = true; P.lit.ash = true;
    PL.autosave();
    H.Menus.open('ending');
  };

  // ---- 闘技場 -----------------------------------------------------------------
  PL.startPitFight = function () {
    const S = H.S, P = H.P;
    const run = P.arenaRun;
    const lv = Math.max(10, P.lv + run.round);
    const n = run.round + 1;
    for (let i = 0; i < n; i++) PL.spawnEnemy(i === 0 ? 'gladiator' : H.pick(['skeleton', 'sandbiter', 'ashknight']), lv, 13 * T + (i - n / 2) * 30, 5 * T, { state: 'chase' });
    S.banner = { text: '第' + (run.round + 1) + '戦', t: 0, boss: true };
    S.pitFight = true;
  };
  PL.checkPit = function () {
    const S = H.S, P = H.P;
    if (!S.pitFight || S.transition) return;
    if (S.enemies.some(e => !e.dead)) return;
    S.pitFight = false;
    const A = H.D.towns.arena, run = P.arenaRun;
    P.arena.wins++;
    const rank = A.ranks.filter(r => P.arena.wins >= r.need).length - 1;
    const win = A.ranks[Math.max(0, P.arena.rank)].win;
    P.gold += win;
    PL.toast('勝利！　+' + win + 'G', '#ffe060');
    if (rank > P.arena.rank) {
      P.arena.rank = rank; const r = A.ranks[rank];
      PL.toast('ランク昇格：称号「' + r.name + '」', '#ffd080');
      if (r.reward) for (const k in r.reward) { if (H.D.items.materials[k]) IT.addMat(P, k, r.reward[k]); else IT.addCons(P, k, r.reward[k]); }
    }
    run.round++;
    if (run.round >= 3) { S.timers.push({ t: 1.5, fn: () => { P.arenaRun = null; PL.travel({ kind: 'town', id: 'zamkal' }, 'south'); PL.toast('3連戦を勝ち抜いた！', '#ffe060'); } }); }
    else S.timers.push({ t: 1.5, fn: () => PL.startPitFight() });
  };
})();

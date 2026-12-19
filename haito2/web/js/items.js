// items.js — 装備の生成、持ち物、主人公の能力値の計算、成長
'use strict';
(function () {
  const IT = H.Items = {};
  let uidc = 1;

  IT.tierOf = function (lv) {
    const t = H.D.items.tierLv; let i = 0;
    for (let k = 0; k < t.length; k++) if (lv >= t[k]) i = k;
    return i;
  };
  IT.rollRarity = function (luck, min) {
    const R = H.D.items.rarity;
    const bonus = (luck || 0) * H.D.items.drops.luckEpic;
    const list = R.map((r, i) => ({ i, w: r.w * (i >= 3 ? 1 + bonus * 20 : 1) }));
    let r = H.wpick(list, 'w').i;
    if (min !== undefined && r < min) r = min;
    return r;
  };
  const AFFIX_POOL = { weapon: ['atk', 'crit', 'elem', 'drain', 'undead'], shield: ['resist', 'mp', 'speed'], head: ['resist', 'mp', 'crit'], body: ['resist', 'mp', 'speed', 'drain'], arms: ['atk', 'crit', 'drain'], legs: ['speed', 'resist', 'mp'], acc: ['atk', 'crit', 'drain', 'resist', 'speed', 'mp', 'undead', 'elem'] };
  IT.rollAffix = function (slot, lv, region, exclude) {
    const A = H.D.items.affixes;
    let pool = AFFIX_POOL[slot].slice();
    if (region === 'ash') pool.push('ashguard');
    pool = pool.filter(p => !exclude.includes(p));
    if (!pool.length) return null;
    const id = H.pick(pool), a = A[id];
    if (id === 'elem') return { id, v: H.pick(a.values) };
    const scale = Math.min(1, 0.25 + lv / 55);
    const v = Math.round(H.lerp(a.min, a.max, Math.random() * scale + (1 - scale) * 0.0 * Math.random()));
    return { id, v: Math.max(a.min, v) };
  };

  // 装備の生成。opts: {slot, wtype, rarity, minRarity, region, legend, luck}
  IT.gen = function (lv, opts) {
    opts = opts || {};
    const I = H.D.items;
    lv = Math.max(1, Math.round(lv));
    let slot = opts.slot;
    if (!slot) slot = H.pick(['weapon', 'weapon', 'shield', 'head', 'body', 'arms', 'legs', 'acc']);
    const it = { uid: Date.now().toString(36) + (uidc++), slot, lv, plus: 0, affixes: [] };
    let leg = null;
    if (opts.legend) { leg = I.legends[opts.legend]; it.slot = slot = leg.slot === 'acc1' ? 'acc' : leg.slot; it.lv = lv = Math.max(lv, leg.lv); it.legend = opts.legend; }
    it.rarity = opts.rarity !== undefined ? opts.rarity : IT.rollRarity(opts.luck, opts.minRarity);
    if (leg) it.rarity = 4;
    const R = I.rarity[it.rarity];
    const tier = IT.tierOf(lv);
    if (slot === 'weapon') {
      const wt = opts.wtype || (leg && leg.wtype) || H.pick(Object.keys(I.weapons));
      const W = I.weapons[wt];
      it.wtype = wt;
      it.name = leg ? leg.name : W.names[tier];
      it.atk = Math.round((4 + lv * 2.2) * W.mul * R.mul);
      if (W.magic) it.mag = Math.round((4 + lv * 2.4) * R.mul);
    } else {
      const A = I.armors[slot];
      it.name = leg ? leg.name : A.names[tier];
      it.def = Math.max(1, Math.round((2 + lv * 0.9) * A.mul * R.mul));
      if (slot === 'shield') it.guard = Math.min(0.8, 0.3 + tier * 0.08 + it.rarity * 0.02);
      if (slot === 'arms') it.atk = Math.round((1 + lv * 0.35) * R.mul);
      if (slot === 'legs') it.spd = Math.min(10, 2 + tier);
    }
    // 付与効果（装飾品は1つ多い）
    const n = R.affix + (slot === 'acc' ? 1 : 0);
    if (leg && leg.fixed) for (const k in leg.fixed) it.affixes.push({ id: k, v: leg.fixed[k] });
    while (it.affixes.length < n) {
      const a = IT.rollAffix(slot, lv, opts.region, it.affixes.map(x => x.id));
      if (!a) break;
      it.affixes.push(a);
    }
    if (opts.region === 'ash' && !leg && Math.random() < 0.3 && !it.affixes.find(a => a.id === 'ashguard')) it.affixes.push({ id: 'ashguard', v: 20 });
    // 未鑑定
    if (it.rarity >= 2 && !leg && Math.random() < I.unidentifiedRate) it.unid = true;
    return it;
  };

  IT.icon = it => it.slot === 'weapon' ? H.D.items.weapons[it.wtype].icon : H.D.items.armors[it.slot].icon;
  IT.color = it => H.D.items.rarity[it.rarity].col;
  IT.title = it => (it.unid ? '未鑑定の' : '') + it.name + (it.plus ? ' +' + it.plus : '');
  IT.enh = it => 1 + H.D.items.enhanceStep * (it.plus || 0);
  IT.atkOf = it => Math.round((it.atk || 0) * IT.enh(it));
  IT.defOf = it => Math.round((it.def || 0) * IT.enh(it));
  IT.magOf = it => Math.round((it.mag || 0) * IT.enh(it));
  IT.value = function (it) {
    const base = 30 + it.lv * it.lv * 1.2 * (1 + it.rarity * 0.6);
    let v = base * H.D.items.sellRate * (1 + (it.plus || 0) * H.D.items.sellEnhanceBonus);
    if (it.unid) v *= 0.5;
    return Math.max(1, Math.floor(v));
  };
  IT.affixText = function (a) {
    const A = H.D.items.affixes[a.id];
    if (a.id === 'elem') return '属性付与：' + H.D.magic.elements[a.v].name.split('・')[0];
    return A.name + ' ' + A.fmt.replace('%d', a.v).replace('%%', '%');
  };
  IT.lines = function (it) {
    if (it.unid) return ['Lv' + it.lv + '　' + H.D.items.rarity[it.rarity].name, '性能：？？？', '付与効果：？？？'];
    const L = ['Lv' + it.lv + '　' + H.D.items.rarity[it.rarity].name + (it.slot === 'weapon' ? '　' + H.D.items.weapons[it.wtype].name : '')];
    const st = [];
    if (it.atk) st.push('攻' + IT.atkOf(it));
    if (it.mag) st.push('魔' + IT.magOf(it));
    if (it.def) st.push('防' + IT.defOf(it));
    if (it.guard) st.push('軽減' + Math.round(it.guard * 100) + '%');
    if (it.spd) st.push('速+' + it.spd + '%');
    L.push(st.join('　'));
    for (const a of it.affixes) L.push('◆' + IT.affixText(a));
    return L;
  };
  IT.slotKey = it => it.slot === 'acc' ? 'acc' : it.slot;

  // ---- 主人公 -----------------------------------------------------------------
  IT.newPlayer = function (name, diff) {
    const B = H.D.balance.player;
    const P = {
      name: name || 'シオン', lv: 1, exp: 0, gold: 300, points: 0,
      base: { str: B.stat, dex: B.stat, int: B.stat, vit: B.stat, agi: B.stat, luk: B.stat },
      hp: 1, mp: 1, mpUp: 0,
      equip: { weapon: null, shield: null, head: null, body: null, arms: null, legs: null, acc1: null, acc2: null },
      bag: [], cons: { hp_s: 5, mp_s: 2, torch: 2, return: 1 }, mats: {}, keys: {},
      books: {}, read: {}, prof: { poison: 0, thunder: 0, ice: 0, fire: 0, holy: 0, void: 0 },
      wprof: { sword: 0, greatsword: 0, spear: 0, axe: 0, dagger: 0, bow: 0, staff: 0 },
      slots: [[null, null, null], [null, null, null]], set: 0, order: ['hero'], party: {},
      shortcuts: ['hp_s', 'mp_s', 'antidote', 'torch'],
      lit: {}, church: 'lantu', lastTown: 'lantu', visited: { lantu: true },
      lamps: {}, wbossDay: {}, firstKill: {}, bossKilled: {},
      status: {}, rest: 0, torch: 0,
      day: 1, clock: 8 * 60, difficulty: diff || 'normal',
      dropBag: null, quests: [], questDone: 0, arena: { wins: 0, rank: 0 }, bestiary: {}, seen: {},
      playTime: 0, loc: { kind: 'town', id: 'lantu', x: null, y: null }, ending: false,
      friendship: {}, chests: {}, shrineUsed: {}, peds: {}, arenaRun: null,
    };
    P.equip.weapon = IT.gen(1, { slot: 'weapon', wtype: 'sword', rarity: 0 });
    P.equip.weapon.name = '見習いの片手剣';
    P.equip.body = IT.gen(1, { slot: 'body', rarity: 0 });
    P.equip.shield = IT.gen(1, { slot: 'shield', rarity: 0 });
    const d = IT.derive(P);
    P.hp = d.maxHp; P.mp = d.maxMp;
    return P;
  };

  IT.forEachEquip = function (P, fn) { for (const k in P.equip) if (P.equip[k] && !P.equip[k].unid) fn(P.equip[k], k); };

  // 能力値の集計
  IT.derive = function (P) {
    const B = H.D.balance.player;
    const L = P.lv;
    let maxHp = B.hp, maxMp = B.mp, maxSt = B.st, str = B.stat;
    for (let l = 2; l <= L; l++) {
      maxHp += l % 5 === 0 ? B.hpUp5 : B.hpUp;
      maxMp += B.mpUp; maxSt += B.stUp;
      str += l % 3 === 0 ? B.strUp3 : B.strUp;
    }
    const s = { str: str + (P.base.str - B.stat), dex: P.base.dex, int: P.base.int, vit: P.base.vit, agi: P.base.agi, luk: P.base.luk };
    maxHp += (s.vit - B.stat) * B.vitHp;
    maxMp += P.mpUp * H.D.balance.mpUpgrade.step;
    const d = { stats: s, atk: 0, mag: 0, def: 0, crit: B.critBase, spd: 0, resist: 0, drain: 0, elem: null, undead: 0, ashguard: 0, guard: 0, wtype: null, mpPlus: 0, twoHand: false };
    IT.forEachEquip(P, (it) => {
      d.atk += IT.atkOf(it); d.def += IT.defOf(it); d.mag += IT.magOf(it);
      if (it.spd) d.spd += it.spd;
      if (it.guard) d.guard = it.guard;
      for (const a of it.affixes) {
        if (a.id === 'atk') d.atk += a.v;
        else if (a.id === 'crit') d.crit += a.v;
        else if (a.id === 'elem') { if (it.slot === 'weapon' || !d.elem) d.elem = a.v; }
        else if (a.id === 'drain') d.drain += a.v;
        else if (a.id === 'resist') d.resist += a.v;
        else if (a.id === 'speed') d.spd += a.v;
        else if (a.id === 'mp') d.mpPlus += a.v;
        else if (a.id === 'undead') d.undead += a.v;
        else if (a.id === 'ashguard') d.ashguard += a.v;
      }
    });
    const w = P.equip.weapon;
    if (w) {
      d.wtype = w.wtype; const W = H.D.items.weapons[w.wtype];
      d.crit += W.crit; d.twoHand = !W.shield;
    }
    // 武技
    d.skills = IT.skillsOf(P, d.wtype);
    if (d.skills.includes('血気') && P.hp <= maxHpCalc(maxHp, P) / 2) s.str += 5;
    maxMp += d.mpPlus;
    if (P.status.curse) maxHp = Math.floor(maxHp * (1 - H.D.balance.status.curse.hpCut));
    d.maxHp = Math.min(B.maxHp, maxHp);
    d.maxMp = Math.min(B.maxMp, maxMp);
    d.maxSt = Math.min(B.maxSt, maxSt);
    d.atk += s.str;
    d.mag += s.int;
    d.def += Math.floor(s.vit * 0.6);
    d.crit += Math.floor((s.dex - 5) * 0.4 + (s.luk - 5) * 0.15);
    d.crit = Math.min(B.critMax, d.crit);
    d.spd += Math.floor((s.agi - 5) * 0.4);
    d.resist += (s.vit - 5) * 0.5;
    d.atkSpd = 1 + (s.agi - 5) * 0.006;
    d.rollMul = 1 + (s.agi - 5) * 0.004 + (d.skills.includes('影走り') ? 0.3 : 0);
    d.magMul = (w && H.D.items.weapons[w.wtype].magic) ? H.D.magic.staffMul : H.D.magic.otherMul;
    return d;
  };
  function maxHpCalc(m) { return m; }

  IT.skillsOf = function (P, wt) {
    if (!wt) return [];
    const list = H.D.balance.skills[wt] || [];
    return list.filter(s => (P.wprof[wt] || 0) >= s.need).map(s => s.name);
  };

  IT.expNeed = lv => H.D.balance.expCurve * lv * (lv + 1);
  IT.levelMul = function (diff) {
    for (const [d, m] of H.D.balance.levelDiff) if (diff >= d) return m;
    return 0;
  };

  // 持ち物
  IT.addCons = (P, id, n) => { P.cons[id] = Math.min(99, (P.cons[id] || 0) + (n || 1)); };
  IT.addMat = (P, id, n) => { P.mats[id] = Math.min(99, (P.mats[id] || 0) + (n || 1)); };
  IT.addEquip = function (P, it) {
    if (P.bag.length >= 100) return false;
    P.bag.push(it); return true;
  };
  IT.matTotal = P => Object.keys(P.mats).filter(k => !H.D.items.materials[k].boss).reduce((a, k) => a + P.mats[k], 0);
  // 素材を n 個消費（ボス素材は除く、安い順）
  IT.spendMats = function (P, n) {
    const keys = Object.keys(P.mats).filter(k => P.mats[k] > 0 && !H.D.items.materials[k].boss)
      .sort((a, b) => H.D.items.materials[a].value - H.D.items.materials[b].value);
    let tot = 0; for (const k of keys) tot += P.mats[k];
    if (tot < n) return false;
    for (const k of keys) { const u = Math.min(n, P.mats[k]); P.mats[k] -= u; n -= u; if (P.mats[k] <= 0) delete P.mats[k]; if (!n) break; }
    return true;
  };
  IT.bossMatTotal = P => Object.keys(P.mats).filter(k => H.D.items.materials[k].boss).reduce((a, k) => a + P.mats[k], 0);
  IT.spendBossMat = function (P) {
    const k = Object.keys(P.mats).find(k => H.D.items.materials[k].boss && P.mats[k] > 0);
    if (!k) return false; P.mats[k]--; if (!P.mats[k]) delete P.mats[k]; return true;
  };
  IT.canEquip = function (P, it, slotKey) {
    if (it.unid) return '未鑑定品は装備できない';
    if (slotKey === 'shield' && P.equip.weapon && !H.D.items.weapons[P.equip.weapon.wtype].shield) return '両手武器では盾を持てない';
    return null;
  };
  IT.equip = function (P, idx, slotKey) {
    const it = P.bag[idx]; if (!it) return;
    slotKey = slotKey || (it.slot === 'acc' ? (P.equip.acc1 ? (P.equip.acc2 ? 'acc1' : 'acc2') : 'acc1') : it.slot);
    const err = IT.canEquip(P, it, slotKey); if (err) return err;
    const old = P.equip[slotKey];
    P.equip[slotKey] = it;
    P.bag.splice(idx, 1);
    if (old) P.bag.push(old);
    if (slotKey === 'weapon' && !H.D.items.weapons[it.wtype].shield && P.equip.shield) { P.bag.push(P.equip.shield); P.equip.shield = null; }
    return null;
  };
  IT.unequip = function (P, slotKey) {
    const it = P.equip[slotKey]; if (!it) return;
    if (P.bag.length >= 100) return '持ち物がいっぱい';
    P.bag.push(it); P.equip[slotKey] = null;
  };
  // 拾ったときの差分表示（攻+3 防−2）
  IT.diffText = function (P, it) {
    if (it.unid) return '未鑑定';
    const key = it.slot === 'acc' ? 'acc1' : it.slot;
    const cur = P.equip[key];
    const parts = [];
    const da = (IT.atkOf(it) + IT.magOf(it)) - (cur ? IT.atkOf(cur) + IT.magOf(cur) : 0);
    const dd = IT.defOf(it) - (cur ? IT.defOf(cur) : 0);
    if (it.atk || it.mag || (cur && (cur.atk || cur.mag))) parts.push('攻' + (da >= 0 ? '+' : '−') + Math.abs(da));
    if (it.def || (cur && cur.def)) parts.push('防' + (dd >= 0 ? '+' : '−') + Math.abs(dd));
    return parts.join(' ');
  };

  // 魔法
  IT.spellList = function (P) {
    const M = H.D.magic, out = [];
    for (const id in M.list) {
      const s = M.list[id];
      if (!P.read[s.elem]) continue;
      if ((P.prof[s.elem] || 0) >= M.unlock[s.tier]) out.push(id);
    }
    return out;
  };
  IT.spellMp = function (P, id) {
    const s = H.D.magic.list[id];
    const ult = (P.prof[s.elem] || 0) >= H.D.magic.unlock[2];
    return Math.ceil(s.mp * (ult ? 1 - H.D.magic.ultMpCut : 1));
  };
})();

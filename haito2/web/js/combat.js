// combat.js — ダメージ計算、敵の攻撃（予兆→発動）、主人公の攻撃と魔法
'use strict';
(function () {
  const T = H.T;
  const C = H.C = {};
  const E = H.Ent;
  const ELEMCOL = { physical: '#ffffff', poison: '#b0f040', thunder: '#b080ff', ice: '#80e8ff', fire: '#ff6040', holy: '#ffffff', void: '#a040c0' };
  C.ELEMCOL = ELEMCOL;

  // 与ダメージ ＝ 攻撃力 × 技倍率 × 属性倍率 × 会心倍率 × レベル差補正 × 100 ÷（100 ＋ 防御力）
  C.formula = function (atk, mult, elemMul, critMul, lvDiff, def) {
    const B = H.D.balance;
    const lvMul = 1 + H.clamp(lvDiff * B.levelDmg, -B.levelDmgCap, B.levelDmgCap);
    return Math.max(1, Math.floor(atk * mult * elemMul * critMul * lvMul * 100 / (100 + Math.max(0, def))));
  };
  C.elemMul = function (atkElem, e) {
    const tbl = H.D.balance.elementTable;
    let m = (tbl[atkElem] || tbl.physical)[e.d.elem || 'physical'] || 1;
    if (e.d.weak && e.d.weak === atkElem) m = Math.max(m, H.D.balance.weakMul);
    if (atkElem === 'holy' && (e.d.cls === 'undead' || e.d.cls === 'ghost')) m = Math.max(m, 1.5);
    return m;
  };

  // シオンの剣の冴え：ボスを倒すほど威力が上がる（仲間の魔力の成長と同じしくみ）
  C.heroPow = function () { const h = H.D.balance.heroPow; return h.base + h.perBoss * Object.keys(H.P.bossKilled).length; };

  // 斬られた敵の反応：のけぞりと潰れ（描画側で使う）
  C.react = function (e, a, k) { e.hitT = 0.2; e.hitA = a; e.hitK = (e.isBoss ? 0.5 : 1) * k; };
  // 命中の手ごたえ：斬り跡・火花・のけぞり
  C.impact = function (e, src, o) {
    const a = Math.atan2(e.y - src.y, e.x - src.x), x = e.x - Math.cos(a) * e.r * 0.4, y = e.y - e.h * 0.45;
    const sw = src.sw, col = o.col || (o.crit ? '#ffd040' : o.big ? '#ffc060' : '#bfe0ff');
    // 斬り跡は刃の進む向きに沿わせる
    let ca = a;
    if (sw && !o.arrow) ca = sw.kind === 'thrust' ? a : a + sw.dir * (sw.kind === 'smash' ? 1.25 : 0.95);
    E.fx({ type: 'cut', x, y, ang: ca, len: (o.big || o.crit ? 24 : 17) + e.r * 0.6, w: o.big || o.crit ? 3.4 : 2.4, life: o.big || o.crit ? 0.2 : 0.15, col });
    E.fx({ type: 'star', x, y, r: o.crit ? 13 : o.big ? 11 : 7, life: 0.12, col });
    const n = o.crit ? 14 : o.big ? 11 : 7;
    for (let i = 0; i < n; i++) {
      const b = a + (Math.random() - 0.5) * 1.5, v = (o.big || o.crit ? 190 : 140) * (0.35 + Math.random() * 0.65);
      E.fx({ type: 'streak', x, y, vx: Math.cos(b) * v, vy: Math.sin(b) * v * 0.8 - 20, grav: 160, life: 0.16 + Math.random() * 0.2, col: Math.random() < 0.4 ? '#ffffff' : col });
    }
    C.react(e, a, o.big || o.crit ? 1.5 : 1);
  };

  // ---- 主人公 → 敵 --------------------------------------------------------------
  C.playerHit = function (e, mult, o) {
    const S = H.S, pl = S.pl, P = H.P, d = S.der;
    if (e.dead || e.invisible > 0) return 0;
    o = o || {};
    if (e.wings > 0 && !o.magic) { E.num(e.x, e.y - e.h, '弾かれた', '#a0a0b0', false, true); H.audio.sfx('metal'); return 0; }
    const elem = o.elem || (o.magic ? 'physical' : (d.elem || 'physical'));
    // 亡霊は物理の半分がすり抜ける
    if (!o.magic && elem === 'physical' && e.d.cls === 'ghost' && Math.random() < 0.5) { E.num(e.x, e.y - e.h, 'すり抜け', '#a0a0c0', false, true); return 0; }
    let atk = o.magic ? (d.mag) * d.magMul : d.atk;
    if (o.magic && elem === 'fire' && S.weather === 'rain') atk *= 0.8;
    let em = C.elemMul(elem, e);
    let crit = d.crit + (o.critBonus || 0);
    let m = o.magic ? mult : mult * C.heroPow();
    // 武技など
    const sk = d.skills;
    if (!o.magic) {
      if (d.wtype === 'dagger' && o.melee) {
        const back = Math.abs(H.angDiff(e.face, Math.atan2(e.y - pl.y, e.x - pl.x))) < Math.PI / 2.5;
        if (back) { m *= 1.8; if (sk.includes('急所')) crit += 20; }
      }
      if (sk.includes('砕き') && (e.d.armored)) m *= 1.15;
      if (sk.includes('打撃修練') && d.wtype === 'staff') m *= 1.25;
      if (sk.includes('返し突き') && pl.justRolled > 0) m *= 1.3;
      if (pl.counterT > 0) { m *= H.D.balance.player.justCounter; pl.counterT = 0; E.num(pl.x, pl.y - 30, '反撃！', '#ffe060', false, true); }
    }
    if (d.undead && (e.d.cls === 'undead' || e.d.cls === 'ghost')) m *= 1 + d.undead / 100;
    if (e.d.cls === 'plant') m *= 0.8;
    if (e.st.vuln) m *= 1 + e.st.vuln.v;
    let def = e.def;
    if (e.st.defdown) def *= 1 + e.st.defdown.v;
    if (e.st.axe) def *= 0.9;
    if (e.st.freeze) m *= H.D.balance.status.freeze.taken;
    if (e.st.paralyze) m *= H.D.balance.status.paralyze.taken;
    const isCrit = !o.noCrit && Math.random() * 100 < crit;
    const dmg = C.formula(atk, m, em, isCrit ? H.D.balance.player.critMul : 1, P.lv - e.lv, def);
    e.hp -= dmg; e.dmgTaken += dmg;
    e.flash = 0.06;
    if (e.state === 'wander' || e.state === 'notice') { e.state = 'chase'; e.alert = 2; e.alertT = 1; }
    // 数字
    const col = o.magic ? ELEMCOL[elem] : (isCrit ? '#ffe040' : (em > 1.05 ? '#ffb080' : '#ffffff'));
    E.num(e.x + H.rr(-4, 4), e.y - e.h * 0.7, dmg, col, isCrit);
    if (em > 1.2) E.num(e.x, e.y - e.h - 6, '弱点', '#ffa040', false, true);
    // 効果
    const hs = isCrit ? 0.1 : (o.heavy || o.fin ? 0.07 : 0.04);
    if (!o.noStop) S.hitstop = Math.max(S.hitstop, o.magic ? 0.03 : hs);
    if (o.magic) { E.burst(e.x, e.y - e.h * 0.5, ELEMCOL[elem], isCrit ? 10 : 5, isCrit ? 110 : 70); C.react(e, Math.atan2(e.y - pl.y, e.x - pl.x), 0.6); }
    else C.impact(e, pl, { crit: isCrit, big: o.heavy || o.fin, col: d.elem ? ELEMCOL[d.elem] : null, arrow: !o.melee });
    if (!o.magic) H.audio.sfx(isCrit ? 'crit' : (o.heavy ? 'hit_blunt' : 'hit'));
    if (isCrit || o.heavy || o.fin) E.shake(isCrit ? 3 : 2, 0.12);
    if (o.kb && !e.isBoss) {
      const a = Math.atan2(e.y - pl.y, e.x - pl.x);
      const k = o.kb * T * 6 * (e.d.cls === 'plant' ? 0.3 : 1);
      e.kbx = Math.cos(a) * k; e.kby = Math.sin(a) * k;
      if (!o.magic) e.stun = Math.max(e.stun, o.heavy ? 0.5 : 0.25);
    }
    if (!o.magic && e.isBoss && o.heavy) e.stun = Math.max(e.stun, 0.12);
    if (d.wtype === 'axe' && !o.magic) e.st.axe = { t: 3 };
    if (sk.includes('重圧') && d.wtype === 'greatsword' && !o.magic) e.st.heavy = { t: 2 };
    // 付与属性の状態異常（少しだけ）
    if (!o.magic && d.elem === 'poison' && Math.random() < 0.2) C.applyEnemyStatus(e, 'poison', 4);
    if (!o.magic && d.elem === 'ice' && Math.random() < 0.08) C.applyEnemyStatus(e, 'freeze', 1);
    if (!o.magic && d.elem === 'thunder' && Math.random() < 0.08) C.applyEnemyStatus(e, 'paralyze', 0.8);
    if (elem === 'fire' && e.st.freeze) delete e.st.freeze;
    // HP吸収
    if (d.drain && !o.magic) { const h = Math.max(1, Math.floor(dmg * d.drain / 100)); P.hp = Math.min(d.maxHp, P.hp + h); }
    if (o.drain) { const h = Math.floor(dmg * o.drain); P.hp = Math.min(d.maxHp, P.hp + h); E.num(pl.x, pl.y - 26, '+' + h, '#60ff80', false, true); }
    // 段階の移行
    if (e.isBoss) C.checkPhase(e);
    if (e.hp <= 0) H.Play.killEnemy(e, o);
    return dmg;
  };
  C.checkPhase = function (e) {
    const r = e.hp / e.maxHp;
    const np = r <= 0.3 ? 2 : r <= 0.7 ? 1 : 0;
    if (np > e.phase && e.hp > 0) {
      e.phase = np;
      E.shake(5, 0.5);
      E.ringFx(e.x, e.y - e.h / 2, 80, '#ffffff', 0.6, 3);
      H.audio.sfx('boom');
      H.Play.toast(e.d.name + '　第' + (np + 1) + '段階', '#ff8060');
      e.cur = null; e.dash = null; e.stT = 0.8;
      H.Play.onBossPhase(e, np);
    }
  };
  C.applyEnemyStatus = function (e, st, sec, extra) {
    if (e.isBoss && (st === 'freeze' || st === 'stop' || st === 'paralyze')) sec = Math.min(sec, 1);
    e.st[st] = Object.assign({ t: sec }, extra || {});
    const col = (H.D.balance.status[st] || {}).col || '#fff';
    if (['freeze', 'paralyze', 'poison'].includes(st)) E.num(e.x, e.y - e.h - 4, H.D.balance.status[st].name, col, false, true);
  };
  C.dotDamage = function (e, s) {
    if (e.dead) return;
    const d = H.S.der;
    const atk = s.magic ? d.mag * d.magMul : e.maxHp * 0.02;
    const dmg = s.magic ? C.formula(atk, s.pow, C.elemMul(s.elem || 'poison', e), 1, H.P.lv - e.lv, e.def * 0.5) : Math.max(1, Math.floor(e.maxHp * 0.02));
    e.hp -= dmg; e.flash = 0.06;
    E.num(e.x, e.y - e.h * 0.7, dmg, ELEMCOL[s.elem || 'poison'], false, true);
    if (e.isBoss) C.checkPhase(e);
    if (e.hp <= 0) H.Play.killEnemy(e, { magic: true, elem: s.elem });
  };

  // ---- 敵 → 主人公 ------------------------------------------------------------
  C.enemyHitsPlayer = function (e, a, sx, sy) {
    const S = H.S, pl = S.pl, P = H.P, d = S.der, B = H.D.balance.player;
    if (pl.state === 'dead' || S.cutscene) return;
    if (pl.inv > 0) { if (pl.state === 'roll' && !pl.dodgeShown) { pl.dodgeShown = true; E.num(pl.x, pl.y - 28, '回避', '#a0e0ff', false, true); } return; }
    if (S.sanctuaryOn && a.st) a = Object.assign({}, a, { st: null });
    sx = sx === undefined ? e.x : sx; sy = sy === undefined ? e.y : sy;
    const fromAng = Math.atan2(sy - pl.y, sx - pl.x);
    let pow = a.pow || 1;
    // ガード
    if (pl.state === 'guard' && P.equip.shield && Math.abs(H.angDiff(pl.face, fromAng)) < Math.PI / 3 * 1.0) {
      if (pl.guardT <= B.justGuard) { // ジャストガード
        H.audio.sfx('jg'); S.hitstop = 0.12;
        E.ringFx(pl.x, pl.y - 10, 22, '#fff8c0', 0.4, 2);
        E.num(pl.x, pl.y - 30, 'ジャストガード', '#fff0a0', false, true);
        if (e) { e.stun = Math.max(e.stun, 1.0); e.cur = null; }
        pl.counterT = B.justWindow;
        if (!d.skills.includes('見切り')) { }
        return;
      }
      const raw = C.formula(e.atk, pow, 1, 1, e.lv - P.lv, d.def);
      const red = d.guard || 0.3;
      const dmg = C.magicResist(Math.max(0, Math.floor(raw * (1 - red))), a);
      pl.stam -= raw * red * 1.2;
      H.audio.sfx('guard');
      E.burst(pl.x + Math.cos(pl.face) * 6, pl.y - 10 + Math.sin(pl.face) * 6, '#ffffff', 5, 60);
      if (pl.stam <= 0) { pl.stam = 0; pl.state = 'stagger'; pl.stagger = B.exhaustStagger; E.num(pl.x, pl.y - 30, 'ガード崩し', '#ff8080', false, true); }
      if (dmg > 0) C.damagePlayer(dmg, a, e, true);
      pl.stDelay = B.stDelay;
      return;
    }
    const tbl = H.D.balance.elementTable;
    let em = 1;
    // 敵の攻撃属性は主人公の防具に影響しないため 1 とする（付与効果の耐性で状態異常のみ防ぐ）
    let mul = pow * (pl.state === 'heavy_charge' ? B.heavy.chargeTaken : 1);
    if (P.status.paralyze) mul *= H.D.balance.status.paralyze.taken;
    if (P.status.freeze) mul *= H.D.balance.status.freeze.taken;
    if (S.weather === 'sandstorm') mul *= 1.1;
    const dmg = C.magicResist(C.formula(e.atk, mul, em, 1, e.lv - P.lv, d.def), a);
    C.damagePlayer(dmg, a, e);
    // ノックバック
    const kb = (a.kb || (pow >= 1.4 ? 1.5 : 0.8)) * T * 5;
    pl.kbx = -Math.cos(fromAng) * kb; pl.kby = -Math.sin(fromAng) * kb;
  };
  // 主人公の「対魔法耐性ゲージ」：魔法（属性つき）の攻撃のダメージをゲージが肩代わりする
  C.magicResist = function (dmg, a) {
    const P = H.P, pl = H.S.pl;
    if (!(a && a.elem && a.elem !== 'physical') || H.Party.leader() !== 'hero') return dmg;
    if (P.res > 0 && dmg > 0) {
      const ab = Math.min(P.res, Math.ceil(dmg * 0.7));
      P.res -= ab; dmg -= ab; P.resT = 3;
      E.num(pl.x + 10, pl.y - 30, '耐魔' + ab, '#c0a0ff', false, true);
      E.ringFx(pl.x, pl.y - 10, 16, '#b080ff', 0.3, 2);
      if (P.res <= 0) { P.res = 0; E.num(pl.x, pl.y - 40, '耐魔が切れた！', '#ff90ff', false, true); }
    }
    return dmg;
  };
  C.damagePlayer = function (dmg, a, e, guarded) {
    const S = H.S, pl = S.pl, P = H.P, d = S.der, B = H.D.balance.player;
    if (P.status.bleed) dmg += Math.ceil(d.maxHp * H.D.balance.status.bleed.hitPct);
    P.hp -= dmg;
    E.num(pl.x, pl.y - 24, dmg, '#ff5050', dmg > d.maxHp * 0.2);
    S.redFlash = 0.4;
    H.audio.sfx('hurt');
    H.vibrate(guarded ? 15 : 35);
    E.shake(guarded ? 1 : 2, 0.15);
    pl.stDelay = B.stHitDelay;
    // アイテム使用は被弾しても中断しない（使用中のまま効果が出る）
    if (pl.castT > 0 && !guarded) { pl.castT = 0; pl.castSpell = null; pl.state = 'idle'; }
    if (!guarded) {
      pl.inv = 0.45; pl.flash = 0.2;
      if (pl.state !== 'roll') { pl.state = 'hurt'; pl.hurtT = dmg > d.maxHp * 0.15 ? 0.5 : 0.3; }
    }
    if (a && a.st && Math.random() < (a.stc || 0) * (1 - Math.min(0.8, d.resist / 100))) C.applyPlayerStatus(a.st);
    if (P.hp <= 0) { P.hp = 0; H.Play.playerDie(); }
  };
  C.applyPlayerStatus = function (st) {
    const P = H.P, S = H.S;
    if (S.sanctuaryOn) return;
    const def = H.D.balance.status[st]; if (!def) return;
    if (st === 'curse') { P.status.curse = true; H.Play.toast('呪われた！最大HPが下がり、MPが回復しない', '#c060ff'); return; }
    P.status[st] = def.sec;
    E.num(S.pl.x, S.pl.y - 34, def.name, def.col, false, true);
  };

  // ---- 敵の攻撃 ---------------------------------------------------------------
  C.startAttack = function (e, a) {
    const S = H.S, pl = S.pl;
    e.cur = a; e.wind = a.wind || 0.6;
    const face = Math.atan2(pl.y - e.y, pl.x - e.x);
    e.face = face;
    const two = (a.pow || 1) >= 1.4 || e.isBoss;
    const base = { t: e.wind, wind: e.wind, atk: a, src: e, two, col: a.col };
    if (a.name && e.isBoss) H.Play.bossCall(a.name);
    switch (a.k) {
      case 'bite': S.hazards.push(Object.assign({ shape: 'sector', x: e.x, y: e.y, ang: face, arc: a.arc || 90, r: a.r * T + e.r, follow: e }, base)); break;
      case 'slam': S.hazards.push(Object.assign({ shape: 'circle', x: e.x, y: e.y, r: a.r * T, follow: e }, base)); break;
      case 'charge': S.hazards.push(Object.assign({ shape: 'line', x: e.x, y: e.y, ang: face, len: a.d * T + 10, w: (a.w || 1) * T, follow: e, noDmg: true }, base)); e.cur.track = true; break;
      case 'target': {
        const n = a.n || 1;
        for (let i = 0; i < n; i++) {
          const ox = i ? H.rr(-2, 2) * T : 0, oy = i ? H.rr(-2, 2) * T : 0;
          S.hazards.push(Object.assign({ shape: 'circle', x: pl.x + ox + pl.vx * 0.3, y: pl.y + oy + pl.vy * 0.3, r: a.r * T, strike: true }, base));
        }
        break;
      }
      case 'rain': {
        for (let i = 0; i < a.n; i++) {
          const ang = Math.random() * Math.PI * 2, rr = Math.sqrt(Math.random()) * a.spreadR * T;
          const cx = i === 0 ? pl.x : pl.x + Math.cos(ang) * rr, cy = i === 0 ? pl.y : pl.y + Math.sin(ang) * rr;
          S.hazards.push(Object.assign({ shape: 'circle', x: cx, y: cy, r: a.r * T, strike: true }, base, { t: e.wind + i * 0.08 }));
        }
        break;
      }
      case 'beam': S.hazards.push(Object.assign({ shape: 'line', x: e.x, y: e.y - 6, ang: face, len: a.len * T, w: a.w * T, beam: true }, base)); break;
      case 'nova': S.hazards.push(Object.assign({ shape: 'nova', x: e.x, y: e.y, safe: a.safe }, base)); E.shake(1, e.wind); break;
      case 'ring': case 'shot': case 'pull': case 'teleport': case 'summon': case 'mpdrain': case 'wings':
        E.fx({ type: 'charge', x: e.x, y: e.y - e.h * 0.5, life: e.wind, col: a.col || ELEMCOL[a.elem || 'physical'], follow: e });
        break;
    }
  };
  C.executeAttack = function (e, a) {
    const S = H.S, pl = S.pl;
    const face = Math.atan2(pl.y - e.y, pl.x - e.x);
    switch (a.k) {
      case 'bite':
        e.lungeT = 0.26; e.lungeA = e.face;
        H.audio.sfx('swing2', 0.7);
        if (a.combo && (e.combo || 0) < a.combo - 1) { e.combo = (e.combo || 0) + 1; C.startAttack(e, Object.assign({}, a, { wind: 0.28 })); return; }
        e.combo = 0; break;
      case 'slam': e.lungeT = 0.26; e.lungeA = null; H.Sw.dust(e.x, e.y, 8 + Math.round(e.r / 2), 40 + e.r * 3); H.audio.sfx('hit_blunt', 0.8); break;
      case 'charge': {
        const h = S.hazards.find(z => z.src === e && z.shape === 'line'); const ang = h ? h.ang : face;
        e.dash = { a: ang, spd: (a.d * T + 10) / 0.35, t: 0.35, atk: a }; H.audio.sfx('swing2'); break;
      }
      case 'shot': {
        const n = a.n || 1, sp = (a.spread || 0) * Math.PI / 180;
        for (let i = 0; i < n; i++) {
          const ang = a.spread >= 360 ? i / n * Math.PI * 2 : face + (n > 1 ? -sp / 2 + sp * i / (n - 1) : 0);
          E.shoot({ x: e.x, y: e.y - Math.min(12, e.h * 0.4), vx: Math.cos(ang) * a.spd * T, vy: Math.sin(ang) * a.spd * T, enemy: true, atk: a, src: e, col: a.col || ELEMCOL[a.elem || 'physical'], life: (a.range || 8) / a.spd + 0.3 });
        }
        H.audio.sfx('shoot');
        break;
      }
      case 'ring': S.rings.push({ x: e.x, y: e.y, r: 4, spd: a.spd * T, max: a.maxR * T, atk: a, src: e, hit: false, col: a.col || '#fff' }); H.audio.sfx('swing2'); break;
      case 'teleport': {
        const behind = Math.atan2(pl.y - e.y, pl.x - e.x);
        let tx = pl.x + Math.cos(behind) * 30, ty = pl.y + Math.sin(behind) * 30;
        if (H.World.blockedPx(S.map, tx, ty, true)) { tx = pl.x - Math.cos(behind) * 30; ty = pl.y - Math.sin(behind) * 30; }
        if (H.World.blockedPx(S.map, tx, ty, true)) { tx = pl.x; ty = pl.y - 30; }
        E.burst(e.x, e.y - 8, '#c0c0e0', 12, 70);
        e.invisible = 0.5; e.tele = { x: tx, y: ty }; H.audio.sfx('tele');
        e.cds = Object.assign(e.cds, {}); e.stT = 0;
        break;
      }
      case 'summon': {
        for (let i = 0; i < a.n; i++) {
          const ang = Math.random() * Math.PI * 2;
          H.Play.spawnEnemy(H.pick(a.ids), Math.max(1, e.lv - 3), e.x + Math.cos(ang) * 28, e.y + Math.sin(ang) * 20, { summoned: true, state: 'chase' });
        }
        E.ringFx(e.x, e.y, 40, '#c0ff80', 0.4);
        break;
      }
      case 'pull': S.pull = { src: e, t: a.dur, str: 70 }; E.fx({ type: 'vortex', x: e.x, y: e.y, life: a.dur, col: '#c080ff', follow: e, r: a.r * T }); H.audio.sfx('void'); break;
      case 'mpdrain': {
        if (H.dist(e.x, e.y, pl.x, pl.y) <= a.r * T) {
          const ash = S.der.ashguard ? 1 - S.der.ashguard / 100 : 1;
          const amt = Math.max(1, Math.round(a.amt * ash));
          H.P.mp = Math.max(0, H.P.mp - amt);
          E.num(pl.x, pl.y - 30, 'MP−' + amt, '#8090ff', false, true);
          for (let i = 0; i < 10; i++) E.fx({ x: pl.x + H.rr(-10, 10), y: pl.y - H.rr(0, 20), vx: (e.x - pl.x) * 0.8, vy: (e.y - pl.y) * 0.8, life: 0.6, col: '#8090ff', add: true });
          H.audio.sfx('ash');
        }
        break;
      }
      case 'wings': e.wings = a.dur; H.Play.toast('灰の翼が広がった！近づけない', '#c0a0d0'); E.ringFx(e.x, e.y - 20, 60, '#c0a0d0', 0.6, 3); break;
    }
  };

  // 予兆の解決
  C.resolveHazard = function (z) {
    const S = H.S, pl = S.pl;
    const a = z.atk;
    if (z.noDmg) return;
    let hit = false;
    if (z.shape === 'sector') hit = E.inSector(z.x, z.y, z.ang, z.arc, z.r, pl.x, pl.y, pl.r);
    else if (z.shape === 'circle') hit = H.dist(z.x, z.y, pl.x, pl.y) <= z.r + pl.r;
    else if (z.shape === 'line') hit = E.distToSeg(pl.x, pl.y, z.x, z.y, z.x + Math.cos(z.ang) * z.len, z.y + Math.sin(z.ang) * z.len) <= z.w / 2 + pl.r;
    else if (z.shape === 'nova') hit = !C.safeFromNova(z);
    // 効果
    const col = z.col || ELEMCOL[a.elem || 'physical'];
    if (z.strike) {
      if (a.elem === 'thunder') { E.fx({ type: 'bolt', x: z.x, y: z.y, life: 0.25, col: '#e0e8ff' }); H.audio.sfx('thunder', 0.6); }
      else if (a.elem === 'ice') { E.fx({ type: 'spike', x: z.x, y: z.y, life: 0.5, col: '#c0f4ff', r: z.r }); H.audio.sfx('ice', 0.6); }
      else { E.fx({ type: 'pillar', x: z.x, y: z.y, life: 0.35, col, r: z.r }); H.audio.sfx('hit_blunt', 0.6); }
      E.burst(z.x, z.y, col, 8, 80);
    } else if (z.shape === 'circle') { E.ringFx(z.x, z.y, z.r, col, 0.3, 3); E.burst(z.x, z.y, col, 10, 90); }
    else if (z.shape === 'sector') { E.fx({ type: 'slash', x: z.x, y: z.y, ang: z.ang, arc: z.arc, r: z.r, life: 0.18, col: z.col || '#ffd0d0' }); }
    else if (z.beam) { E.fx({ type: 'beam', x: z.x, y: z.y, ang: z.ang, len: z.len, w: z.w, life: 0.4, col }); E.shake(4, 0.3); H.audio.sfx('holy'); }
    else if (z.shape === 'nova') { E.fx({ type: 'flash', life: 0.5, col }); E.shake(7, 0.6); H.audio.sfx(a.elem === 'thunder' ? 'thunder' : 'boom'); }
    if (hit) C.enemyHitsPlayer(z.src, a, z.x, z.y);
  };
  C.safeFromNova = function (z) {
    const S = H.S, pl = S.pl, m = S.map;
    if (z.safe === 'tiles') {
      return H.World.specialAt(m, pl.x, pl.y) === 7;
    }
    if (z.safe === 'pillars') {
      for (const o of (m.pillars || [])) {
        if (o.gone) continue;
        const dp = H.dist(o.x, o.y, pl.x, pl.y);
        if (dp > 2.2 * T) continue;
        const aB = Math.atan2(o.y - z.src.y, o.x - z.src.x), aP = Math.atan2(pl.y - o.y, pl.x - o.x);
        if (Math.abs(H.angDiff(aB, aP)) < Math.PI / 2.2) return true;
      }
      return false;
    }
    return false;
  };

  // ---- 主人公の攻撃 -----------------------------------------------------------
  C.weaponSwing = function (kind, mult, fin) {
    const S = H.S, pl = S.pl, d = S.der;
    const wt = d.wtype || 'sword';
    const W = H.D.items.weapons[wt];
    let range = W.range * T + 4, arc = W.arc;
    if (d.skills.includes('間合い')) range *= 1.2;
    if (kind === 'charged' && d.skills.includes('地割り')) { range *= 1.5; arc = Math.min(360, arc * 1.5); }
    if (kind === 'charged' && wt === 'greatsword') arc = 220;
    if (wt === 'bow') {
      const crit = kind === 'charged' && d.skills.includes('集中') ? 10 : 0;
      const n = kind === 'charged' ? 3 : 1;
      for (let i = 0; i < n; i++) {
        const ang = pl.face + (n > 1 ? (i - 1) * 0.12 : 0);
        E.shoot({ x: pl.x + Math.cos(ang) * 6, y: pl.y - 8 + Math.sin(ang) * 6, vx: Math.cos(ang) * 260, vy: Math.sin(ang) * 260, mine: true, mult, crit, sx: pl.x, sy: pl.y, arrow: true, life: W.range * T / 260, r: 3, col: '#fff' });
      }
      H.audio.sfx('bow');
      return;
    }
    H.audio.sfx(fin || wt === 'greatsword' || wt === 'axe' || kind !== 'light' ? 'swing2' : 'swing');
    let hits = 0;
    for (const e of S.enemies) {
      if (e.dead) continue;
      const ok = wt === 'spear'
        ? E.distToSeg(e.x, e.y - 4, pl.x, pl.y - 6, pl.x + Math.cos(pl.face) * range, pl.y - 6 + Math.sin(pl.face) * range) < e.r + 6
        : E.inSector(pl.x, pl.y - 6, pl.face, arc, range, e.x, e.y - 4, e.r);
      if (!ok) continue;
      hits++;
      C.playerHit(e, mult, { melee: true, fin, heavy: kind !== 'light', kb: kind === 'light' ? (fin ? 0.8 : wt === 'spear' ? 0.6 : 0.3) : 1.2 });
    }
    // 壊せる物（根・氷）
    if (kind !== 'light' || hits === 0) H.Play.hitBreakables(pl.x + Math.cos(pl.face) * 12, pl.y + Math.sin(pl.face) * 12, range, null);
    return hits;
  };

  // ---- 魔法 -------------------------------------------------------------------
  C.nearestEnemy = function (x, y, range, exclude) {
    const S = H.S; let best = null, bd = range;
    if (S.lock && !S.lock.dead && H.dist(x, y, S.lock.x, S.lock.y) <= range && !(exclude && exclude.has(S.lock))) return S.lock;
    for (const e of S.enemies) { if (e.dead || e.invisible > 0 || (exclude && exclude.has(e))) continue; const dd = H.dist(x, y, e.x, e.y); if (dd < bd) { bd = dd; best = e; } }
    return best;
  };
  C.castSpell = function (id) {
    const S = H.S, pl = S.pl, P = H.P, d = S.der;
    const sp = H.D.magic.list[id];
    const col = H.D.magic.elements[sp.elem].col;
    let hitCount = 0;
    const hit = (e, pow, o) => { if (e.dead) return 0; hitCount++; return C.playerHit(e, pow, Object.assign({ magic: true, elem: sp.elem, kb: 0.4 }, o || {})); };
    const enemiesIn = (x, y, r) => S.enemies.filter(e => !e.dead && e.invisible <= 0 && H.dist(x, y, e.x, e.y) <= r + e.r);
    H.audio.sfx(sp.elem);
    switch (sp.kind) {
      case 'cone': {
        for (let i = 0; i < 26; i++) { const a = pl.face + H.rr(-0.5, 0.5), s = H.rr(30, 90); E.fx({ x: pl.x, y: pl.y - 8, vx: Math.cos(a) * s, vy: Math.sin(a) * s, life: 0.8, col: i % 2 ? col : '#708020', size: 3, type: 'smoke', add: false }); }
        for (const e of S.enemies) if (!e.dead && E.inSector(pl.x, pl.y, pl.face, sp.arc, sp.range * T, e.x, e.y, e.r)) {
          hitCount++;
          e.st.dot = { t: sp.dotSec, pow: sp.dot, elem: sp.elem, magic: true };
          e.st.defdown = { t: sp.debuff.sec, v: sp.debuff.def };
          C.applyEnemyStatus(e, 'poison', sp.dotSec);
        }
        break;
      }
      case 'single': {
        const e = C.nearestEnemy(pl.x, pl.y, sp.range * T);
        if (!e) { E.num(pl.x, pl.y - 30, '対象なし', '#a0a0a0', false, true); break; }
        E.fx({ type: 'beam', x: pl.x, y: pl.y - 10, ang: Math.atan2(e.y - pl.y, e.x - pl.x), len: H.dist(pl.x, pl.y, e.x, e.y), w: 4, life: 0.3, col });
        hit(e, sp.pow, { drain: sp.drain });
        if (sp.st) C.applyEnemyStatus(e, sp.st, e.isBoss ? (sp.bossSec || 1) : sp.stSec);
        if (sp.debuff) e.st.defdown = { t: sp.debuff.sec, v: sp.debuff.def };
        if (sp.st === 'freeze') E.fx({ type: 'coffin', x: e.x, y: e.y, life: e.isBoss ? 1 : sp.stSec, follow: e, col });
        break;
      }
      case 'zone': S.zonesFx.push({ x: pl.x, y: pl.y, r: sp.radius * T, t: sp.dotSec, tick: 0, kind: 'poison', sp, col }); hitCount++; break;
      case 'strike': {
        const e = C.nearestEnemy(pl.x, pl.y, sp.range * T);
        const tx = e ? e.x : pl.x + Math.cos(pl.face) * 4 * T, ty = e ? e.y : pl.y + Math.sin(pl.face) * 4 * T;
        if (sp.elem === 'thunder') E.fx({ type: 'bolt', x: tx, y: ty, life: 0.3, col: '#e8f0ff' });
        else E.fx({ type: 'spike', x: tx, y: ty, life: 0.6, col, r: sp.radius * T });
        E.ringFx(tx, ty, sp.radius * T, col, 0.35, 2);
        for (const o of enemiesIn(tx, ty, sp.radius * T)) { hit(o, sp.pow); if (sp.st) C.applyEnemyStatus(o, sp.st, sp.stSec); }
        E.shake(2, 0.15);
        break;
      }
      case 'chain': {
        const seen = new Set(); let x = pl.x, y = pl.y - 10;
        for (let j = 0; j < sp.jumps; j++) {
          const e = C.nearestEnemy(x, y, (j ? 5 : sp.range) * T, seen);
          if (!e) break; seen.add(e);
          E.fx({ type: 'zap', x, y, x2: e.x, y2: e.y - 8, life: 0.3, col: '#d0e0ff' });
          hit(e, sp.pow); C.applyEnemyStatus(e, 'paralyze', sp.stSec);
          x = e.x; y = e.y - 8;
        }
        if (!seen.size) E.num(pl.x, pl.y - 30, '対象なし', '#a0a0a0', false, true);
        break;
      }
      case 'multistrike': {
        for (let i = 0; i < sp.hits; i++) S.timers.push({ t: 0.12 + i * 0.14, fn: () => {
          const list = enemiesIn(pl.x, pl.y, sp.radius * T);
          let tx, ty;
          if (list.length && Math.random() < 0.8) { const e = H.pick(list); tx = e.x; ty = e.y; }
          else { const a = Math.random() * Math.PI * 2, r = Math.random() * sp.radius * T; tx = pl.x + Math.cos(a) * r; ty = pl.y + Math.sin(a) * r; }
          E.fx({ type: 'bolt', x: tx, y: ty, life: 0.25, col: '#e8f0ff' });
          H.audio.sfx('thunder', 0.5); E.shake(2, 0.1);
          for (const o of enemiesIn(tx, ty, sp.strikeR * T)) hit(o, sp.pow, { noStop: true });
        } });
        hitCount += 2;
        break;
      }
      case 'nova': {
        E.ringFx(pl.x, pl.y - 6, sp.radius * T, col, 0.45, 4);
        E.burst(pl.x, pl.y - 8, col, 30, 160);
        if (sp.elem === 'void') { E.fx({ type: 'vortex', x: pl.x, y: pl.y, life: 0.8, col: '#a040ff', r: sp.radius * T }); E.shake(6, 0.4); }
        for (const e of enemiesIn(pl.x, pl.y, sp.radius * T)) {
          const pw = sp.undeadPow && (e.d.cls === 'undead' || e.d.cls === 'ghost') ? sp.undeadPow : sp.pow;
          hit(e, pw);
          if (sp.slow) e.st.slow = { t: sp.slowSec, v: sp.slow };
        }
        if (sp.cleanse) { S.hazards = S.hazards.filter(z => !(z.atk && z.atk.st === 'poison' || z.atk && z.atk.st === 'blind')); if (P.status.blind) delete P.status.blind; }
        if (sp.selfCure) { for (const k of ['poison', 'paralyze', 'freeze', 'blind', 'bleed']) delete P.status[k]; }
        if (sp.selfDmg) { const v = Math.floor(d.maxHp * sp.selfDmg); P.hp = Math.max(1, P.hp - v); E.num(pl.x, pl.y - 24, v, '#ff8080', false, true); }
        break;
      }
      case 'homing': {
        for (let i = 0; i < sp.n; i++) {
          const a = pl.face + (i - 1) * 0.6;
          E.shoot({ x: pl.x, y: pl.y - 10, vx: Math.cos(a) * 110, vy: Math.sin(a) * 110, mine: true, magic: true, spell: sp, homing: true, life: 2.2, r: 4, col: '#ff9030', fire: true });
        }
        hitCount++;
        break;
      }
      case 'line': {
        const len = sp.range * T;
        E.fx({ type: 'flame', x: pl.x, y: pl.y - 6, ang: pl.face, len, w: sp.w * T, life: 0.8, col });
        E.shake(4, 0.4);
        for (const e of S.enemies) if (!e.dead && E.distToSeg(e.x, e.y, pl.x, pl.y, pl.x + Math.cos(pl.face) * len, pl.y + Math.sin(pl.face) * len) <= sp.w * T / 2 + e.r) {
          hit(e, sp.pow); e.st.burn = { t: sp.burnSec, pow: sp.burn, elem: 'fire', magic: true };
        }
        H.Play.hitBreakables(pl.x + Math.cos(pl.face) * len / 2, pl.y + Math.sin(pl.face) * len / 2, len / 2, 'fire');
        break;
      }
      case 'regen': pl.buffs.regen = { t: sp.sec, pct: sp.pct, tick: 0 }; E.ringFx(pl.x, pl.y - 8, 24, col, 0.5); hitCount++; break;
      case 'sanctuary': S.zonesFx.push({ x: pl.x, y: pl.y, r: sp.radius * T, t: sp.sec, tick: 0, kind: 'sanctuary', sp, col }); hitCount++; break;
      case 'pull': {
        E.fx({ type: 'vortex', x: pl.x, y: pl.y, life: 0.7, col: '#b060ff', r: sp.radius * T });
        for (const e of enemiesIn(pl.x, pl.y, sp.radius * T)) {
          hitCount++;
          if (!e.isBoss) { const a = Math.atan2(pl.y - e.y, pl.x - e.x); e.kbx = Math.cos(a) * 200; e.kby = Math.sin(a) * 200; }
          e.st.vuln = { t: sp.sec, v: sp.vuln };
        }
        break;
      }
      case 'blackhole': {
        const tx = pl.x + Math.cos(pl.face) * 3 * T, ty = pl.y + Math.sin(pl.face) * 3 * T;
        E.fx({ type: 'vortex', x: tx, y: ty, life: sp.stop, col: '#9030ff', r: sp.radius * T });
        for (const e of enemiesIn(tx, ty, sp.radius * T)) { e.st.stop = { t: sp.stop }; if (!e.isBoss) { e.x = H.lerp(e.x, tx, 0.6); e.y = H.lerp(e.y, ty, 0.6); } }
        S.timers.push({ t: sp.stop, fn: () => { E.ringFx(tx, ty, sp.radius * T, '#c080ff', 0.5, 5); E.shake(8, 0.5); H.audio.sfx('boom'); for (const e of enemiesIn(tx, ty, sp.radius * T)) hit(e, sp.pow); } });
        const v = Math.floor(d.maxHp * sp.selfDmg); P.hp = Math.max(1, P.hp - v); E.num(pl.x, pl.y - 24, v, '#ff8080', false, true);
        hitCount += 3;
        break;
      }
    }
    // 熟練度：唱え切り+1、命中1体ごとに+1（最大+5）
    const gain = Math.min(5, 1 + hitCount);
    const before = P.prof[sp.elem];
    P.prof[sp.elem] = before + gain;
    const U = H.D.magic.unlock;
    for (let t = 1; t <= 2; t++) if (before < U[t] && P.prof[sp.elem] >= U[t]) {
      const nm = Object.values(H.D.magic.list).find(s => s.elem === sp.elem && s.tier === t);
      H.Play.toast((t === 2 ? '奥義「' : '新たな魔法「') + nm.name + '」を会得した！', '#ffe080');
      H.audio.sfx('levelup');
    }
    if (d.skills.includes('魔力循環')) pl.stam = Math.min(d.maxSt, pl.stam + 10);
  };
})();

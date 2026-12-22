// party.js — 仲間（ウィザード・ヒーラー）。自動で付いてきて戦う。敵には狙われない。
'use strict';
(function () {
  const T = H.T, E = H.Ent, C = H.C;
  const PA = H.Party = {};

  PA.defs = {
    wiz: {
      id: 'wiz', name: 'リュカ', job: 'ウィザード', col: '#c890ff', join: 'gurgaroa',
      desc: '攻撃魔法に特化。敵の弱点を突く属性を選んで撃つ。',
      lines: [
        '「……いまの灯、君が点けたのか。」',
        '「ぼくはリュカ。灯環の封印を調べている魔導士だ。」',
        '「攻撃魔法なら任せてくれ。敵の弱点も見抜ける。」',
        '「しばらく、君と一緒に行かせてもらうよ。」',
      ],
    },
    heal: {
      id: 'heal', name: 'ミリア', job: 'ヒーラー', col: '#90ffc0', join: 'ratonaga',
      desc: '回復と支援の魔法が得意。傷を癒し、毒や麻痺を治し、力を高める。',
      lines: [
        '「あなたの傷、ひどいわ……じっとして。」',
        '「わたしはミリア。灯の教会で祈りを捧げてきたの。」',
        '「回復と守りの祈りなら得意よ。」',
        '「あなたの灯を、わたしにも守らせて。」',
      ],
    },
  };
  PA.defs.hero = { id: 'hero', name: 'シオン', job: '剣士', col: '#ffe0a0', desc: '剣で戦う主人公。魔法は使えない。' };
  PA.order = ['wiz', 'heal']; // 加入の順
  PA.ids = ['hero', 'wiz', 'heal'];

  PA.has = id => id === 'hero' || !!(H.P && H.P.party && H.P.party[id]);
  PA.list = () => PA.order.filter(PA.has).map(id => PA.defs[id]);
  PA.nameOf = id => id === 'hero' ? H.P.name : PA.defs[id].name;
  // 隊列：先頭だけ操作できる
  PA.ensure = function () {
    const P = H.P; if (!P) return;
    P.party = P.party || {};
    P.order = (P.order || ['hero']).filter(id => PA.has(id));
    if (!P.order.includes('hero')) P.order.unshift('hero');
    for (const id of PA.order) if (PA.has(id) && !P.order.includes(id)) P.order.push(id);
  };
  PA.leader = () => (H.P.order && H.P.order[0]) || 'hero';

  // ---- スキル（キャラごとに3つ。先頭になると3つのボタンに入る） -----------------
  PA.skills = {
    hero: [
      { id: 'sk_h1', lv: 3, name: '旋風斬', pct: 0.2, cd: 4, cast: 0.12, icon: 'w_sword', col: '#ffffff', desc: '周囲の敵をまとめて斬る' },
      { id: 'sk_h2', lv: 10, name: '閃光突き', pct: 0.3, cd: 6, cast: 0.1, icon: 'w_spear', col: '#c0e0ff', desc: '前方へ踏み込んで貫く' },
      { id: 'sk_h3', lv: 20, name: '破断撃', pct: 0.5, cd: 12, cast: 0.45, icon: 'w_greatsword', col: '#ffd070', desc: '渾身の一撃。ひるませる' },
    ],
    wiz: [
      { id: 'sk_w1', rel: 2, name: 'ファイア・ボルト', pct: 0.2, cd: 3, cast: 0.3, icon: 'mg_fire_0', col: '#ff8030', desc: '追尾する火球を3発' },
      { id: 'sk_w2', rel: 8, name: 'サンダー・チェイン', pct: 0.3, cd: 6, cast: 0.3, icon: 'mg_thunder_0', col: '#ffe860', desc: '最大4体に連鎖し麻痺' },
      { id: 'sk_w3', rel: 16, name: 'ブリザード', pct: 0.5, cd: 14, cast: 0.6, icon: 'mg_ice_1', col: '#80d8ff', desc: '範囲を凍らせる大魔法' },
    ],
    heal: [
      { id: 'sk_p1', rel: 2, name: 'ヒール', pct: 0.25, cd: 5, cast: 0.3, icon: 'mg_holy_0', col: '#90ffc0', desc: 'HP回復＋状態異常を治す' },
      { id: 'sk_p2', rel: 8, name: '加護', pct: 0.3, cd: 20, cast: 0.4, icon: 'mg_holy_1', col: '#ffe890', desc: '攻撃と防御を25秒間アップ' },
      { id: 'sk_p3', rel: 16, name: '聖域', pct: 0.5, cd: 25, cast: 0.5, icon: 'mg_holy_2', col: '#fff0a0', desc: '聖域でHPが回復し続ける' },
    ],
  };
  PA.resMax = () => 40 + H.P.lv * 5;
  PA.mpCost = sk => sk.id.indexOf('sk_h') === 0 ? 0 : Math.max(1, Math.round((H.S && H.S.der ? H.S.der.maxMp : 10) * sk.pct));
  PA.skillsOf = id => PA.skills[id] || [];
  // 習得に必要なレベル：シオンは固定、仲間は加入したときのレベルからの相対
  PA.needLv = function (sk) {
    if (sk.rel === undefined) return sk.lv;
    const who = sk.id.indexOf('sk_w') === 0 ? 'wiz' : 'heal';
    const j = H.P.party && H.P.party[who];
    return ((j && j.lv) || H.P.lv) + sk.rel;
  };
  PA.unlocked = sk => !!(sk && H.P && H.P.lv >= PA.needLv(sk));
  PA.hasSkill = sid => { const s = PA.skillById(sid); return PA.unlocked(s); };
  // レベルが上がって新しいスキルを覚えたら知らせる
  PA.checkUnlocks = function () {
    const P = H.P; P.skSeen = P.skSeen || {};
    for (const id of P.order || ['hero']) for (const sk of PA.skillsOf(id)) {
      if (PA.unlocked(sk) && !P.skSeen[sk.id]) {
        P.skSeen[sk.id] = true;
        H.Play.toast(PA.nameOf(id) + 'は「' + sk.name + '」を習得した！', PA.defs[id].col);
        H.audio.sfx('levelup');
      }
    }
  };
  PA.skillById = function (sid) { for (const k in PA.skills) for (const s of PA.skills[k]) if (s.id === sid) return s; return null; };

  // ---- 加入 -------------------------------------------------------------------
  PA.checkJoin = function () {
    const P = H.P; if (!P) return;
    P.party = P.party || {};
    for (const id of PA.order) {
      const d = PA.defs[id];
      if (!P.party[id] && P.bossKilled[d.join]) {
        P.party[id] = { joined: P.day, lv: P.lv };
        PA.ensure();
        const S = H.S;
        S.timers.push({ t: 1.0, fn: () => {
          H.Play.say(d.name + '（' + d.job + '）', d.lines, () => {
            H.Play.toast('仲間「' + d.name + '」が加わった！', d.col);
            H.audio.sfx('levelup');
            PA.spawn(id, true);
          });
        } });
        return; // 1度に1人
      }
    }
  };

  // ---- 出現 -------------------------------------------------------------------
  PA.active = function () {
    const S = H.S;
    return !!(S && S.pl && S.loc && S.loc.kind !== 'arena');
  };
  PA.spawn = function (id, fx) {
    const S = H.S, pl = S.pl;
    if (S.allies.some(a => a.id === id) || PA.leader() === id) return;
    const a = {
      id, def: PA.defs[id], x: pl.x - 10, y: pl.y + 6, r: 4, facing: 'down', flip: false, state: 'idle', anim: 0,
      castT: 0, cd: { atk: 1.5, big: 6, heal: 0, regen: 8, bless: 0, cure: 0 }, stuck: 0, hx: pl.x, hy: pl.y, tx: 0, ty: 0,
    };
    S.allies.push(a);
    PA.place(a);
    if (fx) { E.burst(a.x, a.y - 12, a.def.col, 24, 90); E.ringFx(a.x, a.y - 8, 30, a.def.col, 0.6, 3); }
  };
  PA.place = function (a) {
    const S = H.S, pl = S.pl, m = S.map;
    const i = H.P.order.indexOf(a.id) - 1;
    const ang = Math.PI * (0.75 + i * 0.5);
    for (let k = 0; k < 8; k++) {
      const x = pl.x + Math.cos(ang + k * 0.8) * 16, y = pl.y + Math.sin(ang + k * 0.8) * 16 * 0.8 + 4;
      if (!H.World.blockedPx(m, x, y)) { a.x = x; a.y = y; return; }
    }
    a.x = pl.x; a.y = pl.y;
  };
  PA.onEnter = function () {
    const S = H.S;
    S.allies = [];
    PA.ensure();
    if (!PA.active()) return;
    for (const id of H.P.order.slice(1)) PA.spawn(id, false);
    PA.checkJoin();
  };

  // ---- ステータス ---------------------------------------------------------------
  PA.atkBase = function (who) {
    const P = H.P, d = H.S.der;
    if (who === 'hero') return d.atk;
    return Math.max(d.atk, d.mag * (d.magMul || 1)) * 0.85 + P.lv * 2.5;
  };
  PA.power = function () { // ボス撃破数で魔法が成長する
    let n = 0; for (const k in H.P.bossKilled) n++;
    return 1 + n * 0.12;
  };
  PA.allyHit = function (e, mult, elem, o) {
    const S = H.S, P = H.P;
    if (e.dead || e.invisible > 0) return 0;
    o = o || {};
    const em = C.elemMul(elem, e);
    let def = e.def; if (e.st.defdown) def *= 1 + e.st.defdown.v;
    const crit = Math.random() < 0.1;
    let m = mult; if (e.st.vuln) m *= 1 + e.st.vuln.v;
    const dmg = C.formula(PA.atkBase(o.who), m * (o.who === 'hero' ? 1 : PA.power()), em, crit ? 1.5 : 1, P.lv - e.lv, def);
    e.hp -= dmg; e.dmgTaken += dmg; e.flash = 0.07;
    if (e.state === 'wander' || e.state === 'notice') { e.state = 'chase'; e.alert = 2; e.alertT = 1; }
    E.num(e.x + H.rr(-4, 4), e.y - e.h * 0.7, dmg, crit ? '#ffe040' : (em > 1.05 ? '#ffb080' : '#d8c8ff'), crit, !crit);
    if (em > 1.2) E.num(e.x, e.y - e.h - 6, '弱点', '#ffa040', false, true);
    if (o.src) C.impact(e, o.src, { crit, big: o.fin });
    else { E.burst(e.x, e.y - e.h * 0.5, o.col || '#c890ff', 7, 80); E.fx({ type: 'star', x: e.x, y: e.y - e.h * 0.5, r: crit ? 12 : 8, life: 0.14, col: o.col || '#c890ff' }); C.react(e, Math.atan2(e.y - S.pl.y, e.x - S.pl.x), 0.8); }
    if (o.kb && !e.isBoss) { const a = Math.atan2(e.y - S.pl.y, e.x - S.pl.x); e.kbx = Math.cos(a) * o.kb * T * 5; e.kby = Math.sin(a) * o.kb * T * 5; }
    if (e.isBoss) C.checkPhase(e);
    if (e.hp <= 0) H.Play.killEnemy(e, { magic: true, elem });
    return dmg;
  };

  // ---- 更新 -------------------------------------------------------------------
  PA.applyBuffs = function (d) { // 毎フレーム、導出値へ支援を反映
    const pl = H.S.pl;
    if (pl && pl.buffs.bless) { d.atk *= 1.15; d.mag *= 1.15; d.def *= 1.15; }
  };
  function enemiesNear(a, r) {
    const out = [];
    for (const e of H.S.enemies) {
      if (e.dead || e.invisible > 0) continue;
      if (e.state === 'wander' && !e.isBoss) continue;
      if (H.dist(a.x, a.y, e.x, e.y) <= r) out.push(e);
    }
    return out;
  }
  function bestElem(e) {
    let best = 'fire', bm = 0;
    for (const el of ['fire', 'ice', 'thunder', 'holy']) { const m = C.elemMul(el, e); if (m > bm + 0.01) { bm = m; best = el; } }
    return best;
  }
  const ELCOL = { fire: '#ff8030', ice: '#80d8ff', thunder: '#ffe860', holy: '#fff0a0' };

  PA.update = function (dt) {
    const S = H.S, P = H.P, pl = S.pl, m = S.map, d = S.der;
    PA.checkUnlocks();
    { const mx = PA.resMax(); if (P.res === undefined || P.res > mx) P.res = mx;
      if (P.resT > 0) P.resT -= dt; else if (P.res < mx) P.res = Math.min(mx, P.res + mx * 0.1 * dt); }
    if (!S.allies || !S.allies.length) return;
    const dead = pl.state === 'dead' || S.plHidden;
    // 支援効果の時間
    if (pl.buffs.bless) { pl.buffs.bless.t -= dt; if (pl.buffs.bless.t <= 0) delete pl.buffs.bless; }
    S.allies.forEach((a, idx) => {
      a.anim += dt * 6;
      H.Sw.tick(a, dt);
      if (a.castT > 0) a.castT -= dt;
      for (const k in a.cd) if (a.cd[k] > 0) a.cd[k] -= dt;
      // ---- 追従 ----
      const slot = H.P.order.indexOf(a.id) - 1;
      const back = pl.face + Math.PI;
      const wantA = back + (slot <= 0 ? -0.9 : 0.9);
      let tx = pl.x + Math.cos(wantA) * 18, ty = pl.y + Math.sin(wantA) * 14;
      const dp = H.dist(a.x, a.y, pl.x, pl.y);
      if (dp > 11 * T) { PA.place(a); E.burst(a.x, a.y - 10, a.def.col, 10, 60); return; }
      // 敵が近ければ距離を取る（魔法職は後ろに下がる）
      const foes = dead ? [] : enemiesNear(a, 9 * T);
      if (foes.length) {
        const f = foes.reduce((b, e) => H.dist(a.x, a.y, e.x, e.y) < H.dist(a.x, a.y, b.x, b.y) ? e : b, foes[0]);
        const fd = H.dist(a.x, a.y, f.x, f.y);
        if (fd < 4.5 * T) { const ang = Math.atan2(a.y - f.y, a.x - f.x); tx = a.x + Math.cos(ang) * 30; ty = a.y + Math.sin(ang) * 30; }
      }
      const dd = H.dist(a.x, a.y, tx, ty);
      let moving = false;
      if (dd > 6) {
        const sp = Math.min(dd * 6, 1.1 * H.D.balance.player.speed * T * (1 + d.spd / 100) * (dp > 4 * T ? 1.25 : 1));
        const ang = Math.atan2(ty - a.y, tx - a.x);
        const ok = E.moveWithCollide(a, Math.cos(ang) * sp * dt, Math.sin(ang) * sp * dt);
        if (!ok) { a.stuck += dt; if (a.stuck > 1.2) { PA.place(a); a.stuck = 0; } } else a.stuck = 0;
        moving = true;
        a.facing = Math.abs(Math.cos(ang)) > Math.abs(Math.sin(ang)) * 1.1 ? 'side' : (Math.sin(ang) > 0 ? 'down' : 'up');
        a.flip = Math.cos(ang) < 0;
      } else a.stuck = 0;
      a.state = a.castT > 0 ? 'cast' : (moving ? 'move' : 'idle');
      if (dead) return;
      // ---- 戦う・支える ----
      if (a.id === 'wiz') wizardAI(a, foes, dt); else if (a.id === 'heal') healerAI(a, foes, dt); else heroAI(a, foes, dt);
    });
  };
  function face(a, x, y) {
    const ang = Math.atan2(y - a.y, x - a.x);
    a.facing = Math.abs(Math.cos(ang)) > Math.abs(Math.sin(ang)) * 1.1 ? 'side' : (Math.sin(ang) > 0 ? 'down' : 'up');
    a.flip = Math.cos(ang) < 0;
  }
  function nearestOf(a, foes) { let b = null, bd = 1e9; for (const e of foes) { const dd = H.dist(a.x, a.y, e.x, e.y); if (dd < bd) { bd = dd; b = e; } } return b; }

  function heroAI(a, foes, dt) {
    const S = H.S, pl = S.pl;
    if (!foes.length) return;
    const tgt = (S.lock && !S.lock.dead && foes.includes(S.lock)) ? S.lock : nearestOf(a, foes);
    if (!tgt) return;
    const dd = H.dist(a.x, a.y, tgt.x, tgt.y);
    // 敵へ向かう（主人公から離れすぎない）
    if (dd > 22 && H.dist(pl.x, pl.y, tgt.x, tgt.y) < 11 * T) {
      const ang = Math.atan2(tgt.y - a.y, tgt.x - a.x);
      E.moveWithCollide(a, Math.cos(ang) * 78 * dt, Math.sin(ang) * 78 * dt);
      a.state = 'move'; face(a, tgt.x, tgt.y);
    }
    if (dd < 26 + tgt.r && a.cd.atk <= 0) {
      a.combo = a.cd.atk > -0.5 ? ((a.combo || 0) + 1) % 3 : 0;
      a.cd.atk = a.combo === 2 ? 1.15 : 0.7; face(a, tgt.x, tgt.y);
      const wt = S.der.wtype || 'sword', el = S.der.elem;
      const sw = H.Sw.start(a, { wt, face: Math.atan2(tgt.y - a.y, tgt.x - a.x), step: a.combo, dur: 0.5 / H.Sw.RATE, range: 28, col: el ? C.ELEMCOL[el] : null });
      a.castT = sw.end; S.combatT = Math.max(S.combatT || 0, 2);
      const fin = a.combo === 2;
      S.timers.push({ t: sw.hitT, fn: () => {
        if (a.sw !== sw || tgt.dead) return;
        H.audio.sfx(wt === 'bow' ? 'bow' : 'swing', 0.6); H.audio.sfx('hit', 0.7);
        PA.allyHit(tgt, fin ? 1.3 : 0.95, 'physical', { who: 'hero', col: '#ffffff', kb: 0.3, src: a, fin });
      } });
    }
  }

  function wizardAI(a, foes, dt) {
    const S = H.S;
    if (!foes.length) return;
    const tgt = (S.lock && !S.lock.dead && foes.includes(S.lock)) ? S.lock : nearestOf(a, foes);
    if (!tgt) return;
    // 大魔法
    if (a.cd.big <= 0 && PA.hasSkill('sk_w3') && (foes.length >= 2 || tgt.isBoss || tgt.tier === 'elite') && H.dist(a.x, a.y, tgt.x, tgt.y) < 8 * T) {
      a.cd.big = 14; a.cd.atk = Math.max(a.cd.atk, 1.0); a.castT = 0.8;
      face(a, tgt.x, tgt.y); H.Sw.cast(a, 'wiz', Math.atan2(tgt.y - a.y, tgt.x - a.x), 0.5);
      const el = bestElem(tgt), col = ELCOL[el];
      H.audio.sfx(el);
      S.timers.push({ t: 0.55, fn: () => {
        if (tgt.dead && !S.enemies.length) return;
        const x = tgt.x, y = tgt.y;
        if (el === 'thunder') E.fx({ type: 'bolt', x, y, life: 0.3, col: '#e8f0ff' }); else E.fx({ type: 'spike', x, y, life: 0.6, col, r: 3 * T });
        E.ringFx(x, y, 3 * T, col, 0.4, 3); E.shake(3, 0.2);
        for (const e of S.enemies) if (!e.dead && e.invisible <= 0 && H.dist(x, y, e.x, e.y) <= 3 * T + e.r) PA.allyHit(e, 3.2, el, { col });
      } });
      E.num(a.x, a.y - 30, '大魔法！', col, false, true);
      return;
    }
    if (a.cd.atk <= 0 && H.dist(a.x, a.y, tgt.x, tgt.y) < 8.5 * T) {
      a.cd.atk = 1.7 + Math.random() * 0.4; a.castT = 0.34;
      face(a, tgt.x, tgt.y); H.Sw.cast(a, 'wiz', Math.atan2(tgt.y - a.y, tgt.x - a.x), 0);
      const el = bestElem(tgt), ang = Math.atan2(tgt.y - 8 - (a.y - 10), tgt.x - a.x);
      H.audio.sfx(el, 0.6);
      E.shoot({ x: a.x, y: a.y - 10, vx: Math.cos(ang) * 190, vy: Math.sin(ang) * 190, mine: true, ally: true, who: 'wiz', mult: 1.5, elem: el, life: 1.6, r: 4, col: ELCOL[el], homing: true });
    }
  }

  function healerAI(a, foes, dt) {
    const S = H.S, P = H.P, pl = S.pl, d = S.der;
    const hpR = P.hp / d.maxHp;
    // 回復
    if (hpR < 0.55 && a.cd.heal <= 0 && PA.hasSkill('sk_p1')) {
      a.cd.heal = hpR < 0.3 ? 4 : 7; a.castT = 0.5;
      const v = Math.floor(d.maxHp * (0.3 + Math.min(0.2, P.lv * 0.004)));
      P.hp = Math.min(d.maxHp, P.hp + v);
      E.num(pl.x, pl.y - 28, '+' + v, '#80ffa0', true);
      E.ringFx(pl.x, pl.y - 6, 22, '#a0ffc0', 0.5, 3); E.burst(pl.x, pl.y - 12, '#c0ffd0', 16, 70);
      E.ringFx(a.x, a.y - 6, 14, '#a0ffc0', 0.4, 2);
      H.audio.sfx('heal'); H.Play.toast(a.def.name + '：「いま癒すわ！」', '#90ffc0');
      face(a, pl.x, pl.y); H.Sw.cast(a, 'heal', Math.atan2(pl.y - a.y, pl.x - a.x), 0.12);
      return;
    }
    // 状態異常を治す
    if (a.cd.cure <= 0 && PA.hasSkill('sk_p1')) {
      const bad = ['poison', 'paralyze', 'freeze', 'blind', 'bleed', 'curse'].filter(k => P.status[k]);
      if (bad.length) {
        for (const k of bad) delete P.status[k];
        a.cd.cure = 8; a.castT = 0.4;
        E.ringFx(pl.x, pl.y - 6, 20, '#ffffa0', 0.5, 2); E.burst(pl.x, pl.y - 12, '#ffffc0', 12, 60);
        E.num(pl.x, pl.y - 28, '浄化', '#fff0a0', false, true); H.audio.sfx('heal');
        face(a, pl.x, pl.y); H.Sw.cast(a, 'heal', Math.atan2(pl.y - a.y, pl.x - a.x), 0.12);
        return;
      }
    }
    if (foes.length) {
      // 戦闘の支援：加護（攻撃・防御アップ）
      if (a.cd.bless <= 0 && !pl.buffs.bless && PA.hasSkill('sk_p2')) {
        a.cd.bless = 35; a.castT = 0.5;
        pl.buffs.bless = { t: 25 };
        E.ringFx(pl.x, pl.y - 6, 26, '#ffe890', 0.6, 3); E.burst(pl.x, pl.y - 14, '#fff0b0', 18, 80);
        E.num(pl.x, pl.y - 30, '加護', '#ffe890', false, true); H.audio.sfx('heal');
        H.Play.toast(a.def.name + '：「加護を授けるわ」', '#ffe890');
        face(a, pl.x, pl.y); H.Sw.cast(a, 'heal', Math.atan2(pl.y - a.y, pl.x - a.x), 0.12);
        return;
      }
      // 継続回復
      if (a.cd.regen <= 0 && hpR < 0.85 && !pl.buffs.regen && PA.hasSkill('sk_p3')) {
        a.cd.regen = 22; a.castT = 0.4;
        pl.buffs.regen = { t: 12, pct: 0.025, tick: 0 };
        E.ringFx(pl.x, pl.y - 8, 24, '#80ff90', 0.5, 2); face(a, pl.x, pl.y); H.Sw.cast(a, 'heal', Math.atan2(pl.y - a.y, pl.x - a.x), 0.12);
        return;
      }
      // 小さな聖なる光で攻撃
      const tgt = nearestOf(a, foes);
      if (tgt && a.cd.atk <= 0 && H.dist(a.x, a.y, tgt.x, tgt.y) < 7 * T) {
        a.cd.atk = 3.2; a.castT = 0.34; face(a, tgt.x, tgt.y); H.Sw.cast(a, 'heal', Math.atan2(tgt.y - a.y, tgt.x - a.x), 0);
        const ang = Math.atan2(tgt.y - 8 - (a.y - 10), tgt.x - a.x);
        E.shoot({ x: a.x, y: a.y - 10, vx: Math.cos(ang) * 170, vy: Math.sin(ang) * 170, mine: true, ally: true, who: 'heal', mult: 0.7, elem: 'holy', life: 1.5, r: 4, col: '#fff0a0', homing: true });
      }
    }
    // MPも少し分ける（HPが十分で戦闘外のとき）
    if (!foes.length && a.cd.cure <= 0 && P.mp < d.maxMp * 0.3 && a.cd.regen <= 0) {
      a.cd.regen = 30; P.mp = Math.min(d.maxMp, P.mp + Math.floor(d.maxMp * 0.2));
      E.num(pl.x, pl.y - 28, 'MP回復', '#80b0ff', false, true); E.ringFx(pl.x, pl.y - 6, 20, '#80b0ff', 0.5, 2);
    }
  }

  // ---- ターン（先頭の入れ替え） -------------------------------------------------
  PA.turn = function () {
    const S = H.S, P = H.P, pl = S.pl;
    PA.ensure();
    if (P.order.length < 2) { H.audio.sfx('error'); H.Play.toast('入れ替えられる仲間がいない', '#c0b0a0'); return; }
    if ((S.turnCD || 0) > 0) return;
    S.turnCD = 0.6;
    const old = P.order[0], next = P.order[1];
    P.order = P.order.slice(1).concat(old);
    const a = (S.allies || []).find(x => x.id === next);
    const ox = pl.x, oy = pl.y;
    if (a) { pl.x = a.x; pl.y = a.y; a.id = old; a.def = PA.defs[old]; a.x = ox; a.y = oy; a.castT = 0; a.state = 'idle'; a.sw = null; }
    pl.sw = null; pl.state = 'idle'; pl.castT = 0; pl.castSpell = null; pl.inv = Math.max(pl.inv, 0.5); pl.charge = 0; pl.guardT = 0;
    E.burst(ox, oy - 12, PA.defs[old].col, 16, 80); E.burst(pl.x, pl.y - 12, PA.defs[next].col, 22, 100);
    E.ringFx(pl.x, pl.y - 8, 26, PA.defs[next].col, 0.5, 3);
    H.audio.sfx('levelup', 0.6);
    H.Play.toast(PA.nameOf(next) + 'に交代！', PA.defs[next].col);
  };

  // ---- スキルと通常攻撃（先頭のキャラが自分で使う） --------------------------------
  PA.useSkill = function (i) {
    const S = H.S, P = H.P, pl = S.pl;
    const sk = PA.skillsOf(PA.leader())[i];
    if (!sk) return;
    if (!PA.unlocked(sk)) { H.audio.sfx('error'); E.num(pl.x, pl.y - 30, 'Lv' + PA.needLv(sk) + 'で習得', '#a0a0c0', false, true); return; }
    S.cds = S.cds || {};
    if ((S.cds[sk.id] || 0) > 0) { H.audio.sfx('error'); return; }
    const cost = PA.mpCost(sk);
    if (P.mp < cost) { H.audio.sfx('error'); E.num(pl.x, pl.y - 30, 'MPが足りない', '#8090ff', false, true); return; }
    P.mp -= cost; S.cds[sk.id] = sk.cd;
    pl.state = 'cast'; pl.castT = sk.cast; pl.castSpell = sk.id;
    const wt = S.der.wtype === 'bow' ? 'sword' : S.der.wtype || 'sword', big = { face: pl.face, wt, big: true, windT: sk.cast, col: null };
    S.combatT = 3;
    if (sk.id === 'sk_h1') H.Sw.start(pl, Object.assign(big, { kind: 'spin', range: 2.4 * T, windT: sk.cast * 0.5, dur: sk.cast + 0.52 }));
    else if (sk.id === 'sk_h2') H.Sw.start(pl, Object.assign(big, { kind: 'thrust', range: 44, windT: sk.cast - 0.03, dur: sk.cast + 0.4, col: '#80c0ff' }));
    else if (sk.id === 'sk_h3') H.Sw.start(pl, Object.assign(big, { kind: 'smash', step: 2, range: 2.6 * T, windT: sk.cast - 0.1, dur: sk.cast + 0.5 }));
    else { const c = H.Sw.cast(pl, PA.leader(), pl.face, sk.cast); c.col = sk.col; }
    H.audio.sfx('cast');
  };
  PA.basicAttack = function () { // 魔法職の通常攻撃（光弾）
    const S = H.S, pl = S.pl, lead = PA.leader();
    pl.state = 'cast'; pl.castT = 0.2; pl.castSpell = 'basic_' + lead; H.Sw.cast(pl, lead, pl.face, 0.18); S.combatT = 3;
  };
  PA.skillCol = function (sid) {
    if (sid.indexOf('basic_') === 0) return PA.defs[sid.slice(6)].col;
    const s = PA.skillById(sid); return s ? s.col : '#fff';
  };
  PA.castSkill = function (sid) {
    const S = H.S, P = H.P, pl = S.pl, d = S.der;
    const who = PA.leader();
    const foesIn = (x, y, r) => S.enemies.filter(e => !e.dead && e.invisible <= 0 && H.dist(x, y, e.x, e.y) <= r + e.r);
    const near = (x, y, r, ex) => C.nearestEnemy(x, y, r, ex);
    const hitH = (e, m, o) => C.playerHit(e, m, Object.assign({ melee: true, heavy: true, kb: 1.0 }, o || {}));
    const hitA = (e, m, el, o) => PA.allyHit(e, m, el, Object.assign({ who }, o || {}));
    let col = PA.skillCol(sid);
    switch (sid) {
      case 'basic_wiz': case 'basic_heal': {
        const tgt = near(pl.x, pl.y, 10 * T);
        const el = sid === 'basic_wiz' ? (tgt ? bestElem(tgt) : 'fire') : 'holy';
        const ang = tgt ? Math.atan2(tgt.y - 8 - (pl.y - 10), tgt.x - pl.x) : pl.face;
        H.audio.sfx(el, 0.6);
        E.shoot({ x: pl.x, y: pl.y - 10, vx: Math.cos(ang) * 200, vy: Math.sin(ang) * 200, mine: true, ally: true, who, mult: sid === 'basic_wiz' ? 1.5 : 0.9, elem: el, life: 1.6, r: 4, col: ELCOL[el], homing: true });
        break;
      }
      // ---- シオン ----
      case 'sk_h1': {
        E.fx({ type: 'ring', x: pl.x, y: pl.y - 4, r0: 10, r1: 2.6 * T, life: 0.4, col: '#ffe0a0', w: 2 });
        H.Sw.dust(pl.x, pl.y, 14, 80);
        H.audio.sfx('swing2'); S.timers.push({ t: 0.17, fn: () => H.audio.sfx('swing2') }); E.shake(2, 0.12);
        for (const e of foesIn(pl.x, pl.y, 2.4 * T)) hitH(e, 1.6);
        break;
      }
      case 'sk_h2': {
        const a = pl.face, len = 4.5 * T;
        const gx = pl.x, gy = pl.y, fcn = E.faceName(a);
        E.fx({ type: 'cut', x: pl.x + Math.cos(a) * len * 0.5, y: pl.y - 10 + Math.sin(a) * len * 0.5, ang: a, len: len + 16, w: 5, life: 0.28, col: '#80c0ff' });
        H.Sw.dust(pl.x, pl.y, 8, 50);
        for (const e of S.enemies) if (!e.dead && e.invisible <= 0 && E.distToSeg(e.x, e.y, pl.x, pl.y, pl.x + Math.cos(a) * len, pl.y + Math.sin(a) * len) <= 0.9 * T + e.r) hitH(e, 2.3, { kb: 0.8 });
        let moved = 0; while (moved < len - 4) { if (!E.moveWithCollide(pl, Math.cos(a) * 4, Math.sin(a) * 4)) break; moved += 4; }
        for (let i = 0; i < 5; i++) E.fx({ type: 'ghost', x: H.lerp(gx, pl.x, i / 5), y: H.lerp(gy, pl.y, i / 5), name: 'pl_sw_' + fcn, fr: 1, flip: fcn === 'side' && Math.cos(a) < 0, life: 0.18 + i * 0.05, col: '#80c0ff' });
        pl.inv = Math.max(pl.inv, 0.35);
        E.burst(pl.x, pl.y - 8, '#c0e0ff', 14, 100); H.audio.sfx('roll');
        break;
      }
      case 'sk_h3': {
        E.ringFx(pl.x + Math.cos(pl.face) * 18, pl.y + Math.sin(pl.face) * 14, 2.6 * T, '#ffd070', 0.4, 4);
        E.burst(pl.x + Math.cos(pl.face) * 20, pl.y - 6, '#ffd070', 26, 170); E.shake(5, 0.3); H.audio.sfx('boom');
        for (const e of S.enemies) if (!e.dead && e.invisible <= 0 && E.inSector(pl.x, pl.y, pl.face, 150, 2.6 * T, e.x, e.y, e.r)) {
          hitH(e, 3.4, { kb: 1.6 });
          if (e.isBoss) e.stun = Math.max(e.stun, 0.3); else e.stun = Math.max(e.stun, 1.3);
        }
        break;
      }
      // ---- リュカ ----
      case 'sk_w1': {
        for (let i = -1; i <= 1; i++) {
          const a = pl.face + i * 0.5;
          E.shoot({ x: pl.x, y: pl.y - 10, vx: Math.cos(a) * 130, vy: Math.sin(a) * 130, mine: true, ally: true, who, mult: 1.5, elem: 'fire', life: 2.2, r: 4, col: '#ff9030', homing: true, fire: true });
        }
        H.audio.sfx('fire');
        break;
      }
      case 'sk_w2': {
        const seen = new Set(); let x = pl.x, y = pl.y - 10, n = 0;
        for (let j = 0; j < 4; j++) {
          const e = near(x, y, (j ? 5 : 9) * T, seen);
          if (!e) break; seen.add(e); n++;
          E.fx({ type: 'zap', x, y, x2: e.x, y2: e.y - 8, life: 0.3, col: '#d0e0ff' });
          hitA(e, 1.7, 'thunder', { col: '#ffe860' }); C.applyEnemyStatus(e, 'paralyze', 1.3);
          x = e.x; y = e.y - 8;
        }
        if (!n) E.num(pl.x, pl.y - 30, '対象なし', '#a0a0a0', false, true);
        H.audio.sfx('thunder', 0.7);
        break;
      }
      case 'sk_w3': {
        const e0 = near(pl.x, pl.y, 9 * T);
        const tx = e0 ? e0.x : pl.x + Math.cos(pl.face) * 4 * T, ty = e0 ? e0.y : pl.y + Math.sin(pl.face) * 4 * T;
        E.fx({ type: 'spike', x: tx, y: ty, life: 0.7, col: '#80d8ff', r: 3 * T });
        E.ringFx(tx, ty, 3 * T, '#80d8ff', 0.45, 4); E.shake(4, 0.25); H.audio.sfx('ice');
        for (const e of foesIn(tx, ty, 3 * T)) { hitA(e, 3.6, 'ice', { col: '#80d8ff', kb: 0.4 }); C.applyEnemyStatus(e, 'freeze', e.isBoss ? 1 : 1.8); }
        break;
      }
      // ---- ミリア ----
      case 'sk_p1': {
        const v = Math.floor(d.maxHp * (0.4 + Math.min(0.2, P.lv * 0.004)));
        P.hp = Math.min(d.maxHp, P.hp + v);
        for (const k of ['poison', 'paralyze', 'freeze', 'blind', 'bleed', 'curse']) delete P.status[k];
        E.num(pl.x, pl.y - 28, '+' + v, '#80ffa0', true); E.ringFx(pl.x, pl.y - 6, 24, '#a0ffc0', 0.5, 3); E.burst(pl.x, pl.y - 12, '#c0ffd0', 18, 80); H.audio.sfx('heal');
        break;
      }
      case 'sk_p2': {
        pl.buffs.bless = { t: 25 };
        E.ringFx(pl.x, pl.y - 6, 26, '#ffe890', 0.6, 3); E.burst(pl.x, pl.y - 14, '#fff0b0', 20, 80); E.num(pl.x, pl.y - 30, '加護', '#ffe890', false, true); H.audio.sfx('heal');
        break;
      }
      case 'sk_p3': {
        S.zonesFx.push({ x: pl.x, y: pl.y, r: 3.2 * T, t: 14, tick: 0, kind: 'sanctuary', sp: { pct: 0.04 }, col: '#fff0a0' });
        E.ringFx(pl.x, pl.y - 4, 3.2 * T, '#fff0a0', 0.6, 4); H.audio.sfx('heal');
        break;
      }
    }
  };
})();

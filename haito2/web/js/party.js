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
  PA.order = ['wiz', 'heal'];

  PA.has = id => !!(H.P && H.P.party && H.P.party[id]);
  PA.list = () => PA.order.filter(PA.has).map(id => PA.defs[id]);

  // ---- 加入 -------------------------------------------------------------------
  PA.checkJoin = function () {
    const P = H.P; if (!P) return;
    P.party = P.party || {};
    for (const id of PA.order) {
      const d = PA.defs[id];
      if (!P.party[id] && P.bossKilled[d.join]) {
        P.party[id] = { joined: P.day };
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
    if (S.allies.some(a => a.id === id)) return;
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
    const i = PA.order.indexOf(a.id);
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
    if (!PA.active()) return;
    for (const id of PA.order) if (PA.has(id)) PA.spawn(id, false);
    PA.checkJoin();
  };

  // ---- ステータス ---------------------------------------------------------------
  PA.atkBase = function () {
    const P = H.P, d = H.S.der;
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
    const dmg = C.formula(PA.atkBase(), m * PA.power(), em, crit ? 1.5 : 1, P.lv - e.lv, def);
    e.hp -= dmg; e.dmgTaken += dmg; e.flash = 0.1;
    if (e.state === 'wander' || e.state === 'notice') { e.state = 'chase'; e.alert = 2; e.alertT = 1; }
    E.num(e.x + H.rr(-4, 4), e.y - e.h * 0.7, dmg, crit ? '#ffe040' : (em > 1.05 ? '#ffb080' : '#d8c8ff'), crit, !crit);
    if (em > 1.2) E.num(e.x, e.y - e.h - 6, '弱点', '#ffa040', false, true);
    E.burst(e.x, e.y - e.h * 0.5, o.col || '#c890ff', 5, 70);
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
    if (!S.allies || !S.allies.length) return;
    const dead = pl.state === 'dead' || S.plHidden;
    // 支援効果の時間
    if (pl.buffs.bless) { pl.buffs.bless.t -= dt; if (pl.buffs.bless.t <= 0) delete pl.buffs.bless; }
    S.allies.forEach((a, idx) => {
      a.anim += dt * 6;
      if (a.castT > 0) a.castT -= dt;
      for (const k in a.cd) if (a.cd[k] > 0) a.cd[k] -= dt;
      // ---- 追従 ----
      const slot = PA.order.indexOf(a.id);
      const back = pl.face + Math.PI;
      const wantA = back + (slot === 0 ? -0.9 : 0.9);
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
      if (a.id === 'wiz') wizardAI(a, foes, dt); else healerAI(a, foes, dt);
    });
  };
  function face(a, x, y) {
    const ang = Math.atan2(y - a.y, x - a.x);
    a.facing = Math.abs(Math.cos(ang)) > Math.abs(Math.sin(ang)) * 1.1 ? 'side' : (Math.sin(ang) > 0 ? 'down' : 'up');
    a.flip = Math.cos(ang) < 0;
  }
  function nearestOf(a, foes) { let b = null, bd = 1e9; for (const e of foes) { const dd = H.dist(a.x, a.y, e.x, e.y); if (dd < bd) { bd = dd; b = e; } } return b; }

  function wizardAI(a, foes, dt) {
    const S = H.S;
    if (!foes.length) return;
    const tgt = (S.lock && !S.lock.dead && foes.includes(S.lock)) ? S.lock : nearestOf(a, foes);
    if (!tgt) return;
    // 大魔法
    if (a.cd.big <= 0 && (foes.length >= 2 || tgt.isBoss || tgt.tier === 'elite') && H.dist(a.x, a.y, tgt.x, tgt.y) < 8 * T) {
      a.cd.big = 14; a.cd.atk = Math.max(a.cd.atk, 1.0); a.castT = 0.6;
      face(a, tgt.x, tgt.y);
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
      a.cd.atk = 1.7 + Math.random() * 0.4; a.castT = 0.3;
      face(a, tgt.x, tgt.y);
      const el = bestElem(tgt), ang = Math.atan2(tgt.y - 8 - (a.y - 10), tgt.x - a.x);
      H.audio.sfx(el, 0.6);
      E.shoot({ x: a.x, y: a.y - 10, vx: Math.cos(ang) * 190, vy: Math.sin(ang) * 190, mine: true, ally: true, mult: 1.5, elem: el, life: 1.6, r: 4, col: ELCOL[el], homing: true });
    }
  }

  function healerAI(a, foes, dt) {
    const S = H.S, P = H.P, pl = S.pl, d = S.der;
    const hpR = P.hp / d.maxHp;
    // 回復
    if (hpR < 0.55 && a.cd.heal <= 0) {
      a.cd.heal = hpR < 0.3 ? 4 : 7; a.castT = 0.5;
      const v = Math.floor(d.maxHp * (0.3 + Math.min(0.2, P.lv * 0.004)));
      P.hp = Math.min(d.maxHp, P.hp + v);
      E.num(pl.x, pl.y - 28, '+' + v, '#80ffa0', true);
      E.ringFx(pl.x, pl.y - 6, 22, '#a0ffc0', 0.5, 3); E.burst(pl.x, pl.y - 12, '#c0ffd0', 16, 70);
      E.ringFx(a.x, a.y - 6, 14, '#a0ffc0', 0.4, 2);
      H.audio.sfx('heal'); H.Play.toast(a.def.name + '：「いま癒すわ！」', '#90ffc0');
      face(a, pl.x, pl.y);
      return;
    }
    // 状態異常を治す
    if (a.cd.cure <= 0) {
      const bad = ['poison', 'paralyze', 'freeze', 'blind', 'bleed', 'curse'].filter(k => P.status[k]);
      if (bad.length) {
        for (const k of bad) delete P.status[k];
        a.cd.cure = 8; a.castT = 0.4;
        E.ringFx(pl.x, pl.y - 6, 20, '#ffffa0', 0.5, 2); E.burst(pl.x, pl.y - 12, '#ffffc0', 12, 60);
        E.num(pl.x, pl.y - 28, '浄化', '#fff0a0', false, true); H.audio.sfx('heal');
        face(a, pl.x, pl.y);
        return;
      }
    }
    if (foes.length) {
      // 戦闘の支援：加護（攻撃・防御アップ）
      if (a.cd.bless <= 0 && !pl.buffs.bless) {
        a.cd.bless = 35; a.castT = 0.5;
        pl.buffs.bless = { t: 25 };
        E.ringFx(pl.x, pl.y - 6, 26, '#ffe890', 0.6, 3); E.burst(pl.x, pl.y - 14, '#fff0b0', 18, 80);
        E.num(pl.x, pl.y - 30, '加護', '#ffe890', false, true); H.audio.sfx('heal');
        H.Play.toast(a.def.name + '：「加護を授けるわ」', '#ffe890');
        face(a, pl.x, pl.y);
        return;
      }
      // 継続回復
      if (a.cd.regen <= 0 && hpR < 0.85 && !pl.buffs.regen) {
        a.cd.regen = 22; a.castT = 0.4;
        pl.buffs.regen = { t: 12, pct: 0.025, tick: 0 };
        E.ringFx(pl.x, pl.y - 8, 24, '#80ff90', 0.5, 2); face(a, pl.x, pl.y);
        return;
      }
      // 小さな聖なる光で攻撃
      const tgt = nearestOf(a, foes);
      if (tgt && a.cd.atk <= 0 && H.dist(a.x, a.y, tgt.x, tgt.y) < 7 * T) {
        a.cd.atk = 3.2; a.castT = 0.3; face(a, tgt.x, tgt.y);
        const ang = Math.atan2(tgt.y - 8 - (a.y - 10), tgt.x - a.x);
        E.shoot({ x: a.x, y: a.y - 10, vx: Math.cos(ang) * 170, vy: Math.sin(ang) * 170, mine: true, ally: true, mult: 0.7, elem: 'holy', life: 1.5, r: 4, col: '#fff0a0', homing: true });
      }
    }
    // MPも少し分ける（HPが十分で戦闘外のとき）
    if (!foes.length && a.cd.cure <= 0 && P.mp < d.maxMp * 0.3 && a.cd.regen <= 0) {
      a.cd.regen = 30; P.mp = Math.min(d.maxMp, P.mp + Math.floor(d.maxMp * 0.2));
      E.num(pl.x, pl.y - 28, 'MP回復', '#80b0ff', false, true); E.ringFx(pl.x, pl.y - 6, 20, '#80b0ff', 0.5, 2);
    }
  }
})();

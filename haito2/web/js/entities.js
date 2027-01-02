// entities.js — 主人公、モンスター、弾、攻撃予兆、粒子、拾い物
'use strict';
(function () {
  const T = H.T;
  const E = H.Ent = {};

  // ---- 移動と当たり ----------------------------------------------------------
  E.moveWithCollide = function (o, dx, dy, fly) {
    const m = H.S.map, r = o.r || 5;
    const tryMove = (nx, ny) => {
      for (const [ox, oy] of [[-r, -r * 0.6], [r, -r * 0.6], [-r, r * 0.4], [r, r * 0.4]]) {
        if (H.World.blockedPx(m, nx + ox, ny + oy, fly)) return false;
      }
      return true;
    };
    let moved = false;
    if (dx && tryMove(o.x + dx, o.y)) { o.x += dx; moved = true; } else if (dx) o.hitWallX = true;
    if (dy && tryMove(o.x, o.y + dy)) { o.y += dy; moved = true; } else if (dy) o.hitWallY = true;
    return moved;
  };
  E.inSector = function (cx, cy, ang, arcDeg, range, x, y, rr) {
    const d = Math.hypot(x - cx, y - cy);
    if (d > range + (rr || 0)) return false;
    if (arcDeg >= 360) return true;
    if (d < (rr || 0) + 2) return true;
    return Math.abs(H.angDiff(ang, Math.atan2(y - cy, x - cx))) <= arcDeg * Math.PI / 360 + (rr || 0) / Math.max(d, 1);
  };
  E.distToSeg = function (px, py, ax, ay, bx, by) {
    const vx = bx - ax, vy = by - ay, l2 = vx * vx + vy * vy;
    let t = l2 ? ((px - ax) * vx + (py - ay) * vy) / l2 : 0; t = H.clamp(t, 0, 1);
    return Math.hypot(px - (ax + vx * t), py - (ay + vy * t));
  };

  // ---- 粒子 -------------------------------------------------------------------
  E.fx = function (o) { H.S.fx.push(Object.assign({ vx: 0, vy: 0, life: 0.5, t: 0, size: 1, grav: 0, col: '#fff', add: false }, o)); };
  E.burst = function (x, y, col, n, spd, opts) {
    for (let i = 0; i < n; i++) {
      const a = Math.random() * Math.PI * 2, s = (spd || 60) * (0.3 + Math.random() * 0.7);
      E.fx(Object.assign({ x, y, vx: Math.cos(a) * s, vy: Math.sin(a) * s - 10, life: 0.25 + Math.random() * 0.35, col, size: Math.random() < 0.3 ? 2 : 1, grav: 60, add: true }, opts || {}));
    }
  };
  E.ringFx = function (x, y, r, col, life, w) { E.fx({ type: 'ring', x, y, r0: 2, r1: r, life: life || 0.35, col, w: w || 2 }); };
  E.num = function (x, y, txt, col, big, small) { H.S.nums.push({ x, y, txt: String(txt), col: col || '#fff', big, small, t: 0, vx: H.rr(-8, 8) }); };
  E.shake = function (amt, dur) { const S = H.S; if (amt > S.shake.a || S.shake.t <= 0) { S.shake.a = amt; S.shake.t = dur; S.shake.d = dur; } };

  // ---- 主人公 -----------------------------------------------------------------
  E.newPlayer = function (x, y) {
    return {
      kind: 'player', x, y, r: 5, face: Math.PI / 2, facing: 'down', flip: false,
      state: 'idle', st: 0, anim: 0, combo: 0, comboT: 0, lag: 0, inv: 0, stDelay: 0,
      charge: 0, guardT: 0, rollDir: 0, castT: 0, castSpell: null, useT: 0, useItem: null,
      kbx: 0, kby: 0, hurtT: 0, flash: 0, regenT: 0, mpT: 0, counterT: 0, justRolled: 0,
      stagger: 0, hitList: null, slideVx: 0, slideVy: 0, stepT: 0, buffs: {}, deadT: 0,
    };
  };
  E.faceName = function (a) {
    const c = Math.cos(a), s = Math.sin(a);
    if (Math.abs(c) > Math.abs(s) * 1.1) return 'side';
    return s > 0 ? 'down' : 'up';
  };

  // ---- モンスター -------------------------------------------------------------
  E.newEnemy = function (id, lv, x, y, opts) {
    opts = opts || {};
    const MD = H.D.monsters, F = MD.formula;
    const isBoss = !!MD.bosses[id];
    const d = isBoss ? MD.bosses[id] : MD.list[id];
    const lvl = Math.max(1, Math.round(lv));
    let hp = (F.hp[0] + F.hp[1] * lvl + F.hp[2] * lvl * lvl) * (d.hp || 1);
    let atk = (F.atk[0] + F.atk[1] * lvl) * (d.atk || 1);
    let def = (F.def[0] + F.def[1] * lvl) * (d.def || 1);
    let tier = isBoss ? d.tier : (opts.elite ? 'elite' : 'normal');
    hp *= H.D.balance.enemyHp || 1; // 攻撃を速くした分の調整
    if (isBoss) hp *= H.D.balance.bossHp.base + H.D.balance.bossHp.perLv * lvl; // シオンと仲間の成長に合わせ、後のボスほど厚くする
    if (tier === 'elite') hp *= F.eliteHp;
    if (tier === 'wander') hp *= F.wanderHp;
    if (tier === 'mid') hp *= F.midHp;
    if (tier === 'big') hp *= F.bigHp;
    if (opts.dungeon) { hp *= H.D.dungeons.rules.hpMul; atk *= H.D.dungeons.rules.atkMul; }
    if (opts.mul) { hp *= opts.mul; atk *= opts.mul; }
    atk *= H.D.balance.difficulty[H.P.difficulty].atk;
    const spr = isBoss ? d.spr : 'm_' + id;
    const info = H.sprInfo(spr) || [0, 0, 16, 16, 1];
    return {
      kind: 'enemy', id, d, lv: lvl, tier, isBoss, boss: isBoss,
      x, y, hx: x, hy: y, r: d.r || 6, spr, w: info[2], h: info[3],
      hp: Math.round(hp), maxHp: Math.round(hp), atk, def, spd: (d.spd || 2) * T,
      state: isBoss ? 'chase' : 'wander', stT: H.rr(0.5, 2), face: 0, flip: false, anim: Math.random() * 4,
      cds: {}, cur: null, wind: 0, flash: 0, kbx: 0, kby: 0, stun: 0, st: {}, dead: false, deathT: 0,
      phase: 0, alert: 0, lastSeen: null, searchT: 0, wanderTo: null, dash: null, invisible: 0,
      elite: tier === 'elite', fly: !!d.fly, phaseWall: !!d.phase, combo: 0, dmgTaken: 0, wings: 0,
      region: opts.region, zone: opts.zone, room: opts.room, patrol: opts.patrol, pi: 0, summoned: opts.summoned,
    };
  };

  // 気付き判定
  function canNotice(e, pl) {
    const S = H.S;
    const d = H.dist(e.x, e.y, pl.x, pl.y) / T;
    let sight = S.night ? ((e.d.cls === 'undead' || e.d.cls === 'ghost') ? 8 : 5) : 8;
    if (e.d.cls === 'undead' && S.night) sight *= 1.5;
    if (S.weather === 'fog') sight *= 0.7;
    let hear = pl.state === 'attack' || pl.state === 'cast' ? 10 : (pl.walking ? 4 : (pl.moving ? 7 : 2));
    if (S.inGrass) { sight *= 0.5; hear *= 0.5; }
    if (d <= hear) return true;
    if (d <= sight) {
      const a = Math.atan2(pl.y - e.y, pl.x - e.x);
      if (Math.abs(H.angDiff(e.face, a)) < Math.PI / 4 + 0.05) return true;
    }
    return false;
  }

  E.updateEnemy = function (e, dt) {
    const S = H.S, pl = S.pl;
    e.anim += dt * 6;
    if (e.flash > 0) e.flash -= dt;
    if (e.hitT > 0) e.hitT -= dt;
    if (e.lungeT > 0) e.lungeT -= dt;
    // 状態異常
    for (const k in e.st) { e.st[k].t -= dt; if (e.st[k].t <= 0) delete e.st[k]; }
    if (e.st.poison || e.st.dot) {
      const s = e.st.dot || e.st.poison;
      s.tick = (s.tick || 0) + dt;
      if (s.tick >= 1) { s.tick -= 1; H.C.dotDamage(e, s); }
    }
    if (e.st.burn) { const s = e.st.burn; s.tick = (s.tick || 0) + dt; if (s.tick >= 1) { s.tick -= 1; H.C.dotDamage(e, s); } }
    if (e.dead) return;
    // ノックバック
    if (Math.abs(e.kbx) + Math.abs(e.kby) > 1) {
      E.moveWithCollide(e, e.kbx * dt, e.kby * dt, e.fly || e.phaseWall);
      e.kbx *= 0.82; e.kby *= 0.82;
    }
    if (e.st.freeze || e.st.paralyze || e.st.stop) return;
    if (e.stun > 0) { e.stun -= dt; return; }
    const slow = (e.st.slow ? 1 - e.st.slow.v : 1) * (e.st.heavy ? 0.85 : 1) * (e.st.poison ? 0.9 : 1);
    const dpl = H.dist(e.x, e.y, pl.x, pl.y);
    const plDead = pl.state === 'dead' || S.plHidden;
    for (const k in e.cds) e.cds[k] -= dt;
    if (e.invisible > 0) { e.invisible -= dt; if (e.invisible <= 0 && e.tele) { e.x = e.tele.x; e.y = e.tele.y; e.tele = null; E.burst(e.x, e.y - 8, '#e0d0ff', 12, 70); H.audio.sfx('tele'); } else return; }
    if (e.wings > 0) e.wings -= dt;
    // 突進中
    if (e.dash) {
      const dsh = e.dash;
      dsh.t -= dt;
      const step = dsh.spd * dt;
      E.moveWithCollide(e, Math.cos(dsh.a) * step, Math.sin(dsh.a) * step, e.fly);
      if (!dsh.hit && H.dist(e.x, e.y, pl.x, pl.y) < e.r + pl.r + 4) { dsh.hit = true; H.C.enemyHitsPlayer(e, dsh.atk); }
      if (S.frame % 3 === 0) E.fx({ x: e.x + H.rr(-4, 4), y: e.y - 2, vy: -10, life: 0.3, col: 'rgba(200,190,170,0.7)', size: 2, type: 'smoke' });
      if (dsh.t <= 0 || e.hitWallX || e.hitWallY) { e.dash = null; e.state = 'chase'; e.stT = 0.4; }
      e.hitWallX = e.hitWallY = false;
      return;
    }
    // 攻撃の溜め中
    if (e.cur) {
      e.wind -= dt;
      if (e.cur.track && e.wind > 0.25) e.face = Math.atan2(pl.y - e.y, pl.x - e.x);
      if (e.wind <= 0) { H.C.executeAttack(e, e.cur); e.cur = null; e.stT = e.isBoss ? 0.35 : 0.6; }
      return;
    }
    if (e.stT > 0) e.stT -= dt;
    const fleeing = e.d.flee && e.hp < e.maxHp * 0.2;
    switch (e.state) {
      case 'wander': {
        if (!plDead && canNotice(e, pl)) { e.state = 'notice'; e.stT = 0.6; e.alert = 1; break; }
        if (e.patrol) { // 巡回
          const p = e.patrol[e.pi % e.patrol.length];
          const a = Math.atan2(p.y - e.y, p.x - e.x);
          if (H.dist(e.x, e.y, p.x, p.y) < 10) e.pi++;
          e.face = a; E.moveWithCollide(e, Math.cos(a) * e.spd * 0.6 * dt * slow, Math.sin(a) * e.spd * 0.6 * dt * slow, e.fly);
          if (e.isBoss && dpl < 7 * T && !plDead) { e.state = 'chase'; H.Play.onBossEngage(e); }
          break;
        }
        if (e.stT <= 0 || !e.wanderTo) {
          e.stT = H.rr(1.5, 3.5);
          const a = Math.random() * Math.PI * 2, r = H.rr(0, 3 * T);
          e.wanderTo = Math.random() < 0.4 ? null : { x: e.hx + Math.cos(a) * r, y: e.hy + Math.sin(a) * r };
        }
        if (e.wanderTo) {
          const a = Math.atan2(e.wanderTo.y - e.y, e.wanderTo.x - e.x);
          e.face = a;
          if (H.dist(e.x, e.y, e.wanderTo.x, e.wanderTo.y) < 4 || !E.moveWithCollide(e, Math.cos(a) * e.spd * 0.35 * dt * slow, Math.sin(a) * e.spd * 0.35 * dt * slow, e.fly)) e.wanderTo = null;
        }
        break;
      }
      case 'notice': {
        e.face = Math.atan2(pl.y - e.y, pl.x - e.x);
        if (e.stT <= 0) {
          if (canNotice(e, pl) || dpl < 5 * T) {
            e.state = 'chase'; e.alert = 2; e.alertT = 1;
            // 群れに伝える
            for (const o of S.enemies) if (o !== e && !o.dead && o.state === 'wander' && H.dist(o.x, o.y, e.x, e.y) < 8 * T) { o.state = 'chase'; o.alert = 2; o.alertT = 1; }
          } else { e.state = 'wander'; e.alert = 0; }
        }
        break;
      }
      case 'chase': {
        if (plDead) { e.state = 'wander'; e.alert = 0; break; }
        e.face = Math.atan2(pl.y - e.y, pl.x - e.x);
        const seen = dpl < 12 * T;
        if (seen) { e.lastSeen = { x: pl.x, y: pl.y }; e.searchT = 15; }
        else { e.searchT -= dt; if (e.searchT <= 0 && !e.isBoss) { e.state = 'wander'; e.alert = 0; e.hx = e.x; e.hy = e.y; break; } }
        if (fleeing) { e.state = 'flee'; break; }
        // 攻撃を選ぶ
        const atks = E.attacksOf(e);
        const ready = atks.filter(a => (e.cds[a.idx] || 0) <= 0 && E.inRange(e, a, dpl));
        if (ready.length && e.stT <= 0) {
          const a = H.pick(ready);
          e.cds[a.idx] = a.cd * (e.isBoss ? 1 : H.rr(0.9, 1.3));
          H.C.startAttack(e, a);
          break;
        }
        // 間合い
        const ranged = e.d.ai === 'ranged';
        const want = ranged ? 6 * T : (e.isBoss ? e.r + 18 : e.r + 10);
        const tgt = seen ? pl : e.lastSeen;
        if (!tgt) break;
        const dd = H.dist(e.x, e.y, tgt.x, tgt.y);
        let a = Math.atan2(tgt.y - e.y, tgt.x - e.x);
        let sp = e.spd * slow * (S.night && !e.isBoss ? 1.05 : 1) * (e.d.cls === 'undead' && !S.night ? 0.7 : 1);
        if (e.d.ai === 'static') sp *= 0.3;
        if (ranged && dd < 3.5 * T) { a += Math.PI; sp *= 0.8; }
        else if (dd < want) { // 周回
          a += Math.PI / 2 * (e.uid % 2 ? 1 : -1); sp *= 0.35;
        }
        const ok = E.moveWithCollide(e, Math.cos(a) * sp * dt, Math.sin(a) * sp * dt, e.fly || e.phaseWall);
        if (!ok) { // 壁で詰まったら横に避ける
          const b = a + (Math.random() < 0.5 ? 1.2 : -1.2);
          E.moveWithCollide(e, Math.cos(b) * sp * dt, Math.sin(b) * sp * dt, e.fly);
        }
        break;
      }
      case 'flee': {
        const a = Math.atan2(e.y - pl.y, e.x - pl.x);
        e.face = a + Math.PI;
        E.moveWithCollide(e, Math.cos(a) * e.spd * 1.1 * dt, Math.sin(a) * e.spd * 1.1 * dt, e.fly);
        if (dpl > 14 * T) { e.state = 'wander'; e.hx = e.x; e.hy = e.y; }
        break;
      }
    }
    e.flip = Math.cos(e.face) < 0;
  };
  E.attacksOf = function (e) {
    if (e.isBoss) return (e.d.phases[e.phase] || e.d.phases[0]).map((a, i) => Object.assign({ idx: e.phase * 10 + i }, a));
    return e.d.atks.map((a, i) => Object.assign({ idx: i }, a));
  };
  E.inRange = function (e, a, d) {
    const t = d / T;
    switch (a.k) {
      case 'bite': return t <= a.r + e.r / T + 0.3;
      case 'slam': return t <= a.r * 0.9 + e.r / T;
      case 'charge': return t <= a.d + 1 && t > 1.2;
      case 'shot': return t <= (a.range || 8);
      case 'target': case 'rain': return t <= 10;
      case 'ring': return t <= (a.maxR || 6);
      case 'beam': return t <= a.len;
      case 'pull': return t <= a.r && t > 2.5;
      case 'teleport': return t > 2.5 && t < 12;
      case 'summon': return H.S.enemies.filter(o => o.summoned && !o.dead).length < 4;
      case 'mpdrain': return t <= a.r;
      case 'nova': return true;
      case 'wings': return e.hp < e.maxHp * 0.3;
    }
    return false;
  };

  // ---- 弾 ---------------------------------------------------------------------
  E.shoot = function (o) {
    H.S.projs.push(Object.assign({ t: 0, life: 2, r: 3, col: '#fff', pierce: false, hit: new Set() }, o));
  };
})();

// menus.js — タイトル、会話、各種施設、メインメニュー、地図、エンディング（即時型UI）
'use strict';
(function () {
  const U = H.UI, IT = H.Items;
  const M = H.Menus = { stack: [] };
  const DEFS = {};
  const PL = () => H.Play;

  M.open = function (name, args) {
    const def = DEFS[name];
    if (!def) { console.warn('menu?', name); return; }
    const o = { name, args: args || {}, t: 0, st: {} };
    if (def.init) def.init(o);
    if (o.cancel) return;
    M.stack.push(o);
    H.input.setMode('ui');
    H.input.consumeAll();
    if (!def.quiet) H.audio.sfx('menu');
  };
  M.close = function () {
    const o = M.stack.pop();
    if (!M.stack.length) { H.input.setMode(H.scene === 'game' ? 'game' : 'ui'); H.input.consumeAll(); }
    if (o && o.after) o.after();
  };
  M.closeAll = function () { while (M.stack.length) M.close(); };
  M.top = () => M.stack[M.stack.length - 1];
  M.isOpen = () => M.stack.length > 0;
  M.draw = function (dt) {
    const top = M.top(); if (!top) return;
    // 下の層は飾りとして描く（操作は最上層だけ）
    const taps = U.taps; U.taps = [];
    for (let i = 0; i < M.stack.length - 1; i++) { const o = M.stack[i]; if (DEFS[o.name].keepBelow) DEFS[o.name].draw(o, true); }
    U.taps = taps;
    top.t += dt;
    DEFS[top.name].draw(top, false);
    if (U.press.back && M.top() === top) { if (DEFS[top.name].back) DEFS[top.name].back(top); else if (!DEFS[top.name].noBack) { H.audio.sfx('cancel'); M.close(); } }
  };
  M.back = function () { // Android の戻るボタン
    const top = M.top(); if (!top) return false;
    const def = DEFS[top.name];
    if (def.noBack) return true;
    if (def.back) def.back(top); else { H.audio.sfx('cancel'); M.close(); }
    return true;
  };

  // 共通：大きい枠
  const BIG = { x: 8, y: 6, w: 368, h: 204 };
  function bigPanel(o, title) {
    U.dim(0.55);
    U.panel(BIG.x, BIG.y, BIG.w, BIG.h, { title });
    if (closeBtn()) { H.audio.sfx('cancel'); M.close(); return true; }
    return false;
  }
  function closeBtn() { return U.button(BIG.x + BIG.w - 20, BIG.y + 4, 16, 12, '×', { size: 8, sfx: 'cancel' }); }
  function midPanel(w, h, title) {
    U.dim(0.5);
    const x = H.W / 2 - w / 2, y = H.H / 2 - h / 2;
    U.panel(x, y, w, h, { title });
    return { x, y, w, h };
  }
  function goldLine(x, y) { U.icon('i_gold', x - 2, y - 7, 0.8); U.text(H.fmt(H.P.gold) + ' G', x + 12, y, 7, '#ffe080', 'left', { bold: true }); }
  function npcPortrait(spr, x, y) {
    const u = H.u;
    u.fillStyle = 'rgba(0,0,0,0.4)'; U.rr(u, x, y, 28, 34, 3); u.fill();
    u.strokeStyle = 'rgba(214,176,104,0.6)'; u.lineWidth = 0.5; U.rr(u, x, y, 28, 34, 3); u.stroke(); u.lineWidth = 1;
    if (spr) H.spr(u, spr, Math.floor(performance.now() / 500) % 2, x + 6, y + 6, false, 1, 1);
  }
  function itemRow(it, x, y, w, h, sel, extra) {
    const u = H.u;
    if (sel) { u.fillStyle = 'rgba(214,176,104,0.22)'; u.fillRect(x, y, w, h); }
    U.icon(IT.icon(it), x + 2, y + h / 2 - 8);
    U.text(IT.title(it), x + 20, y + h / 2, 6.5, IT.color(it), 'left', { max: w - 70 });
    if (extra) U.text(extra, x + w - 4, y + h / 2, 6, '#c8c0b0', 'right');
    u.fillStyle = 'rgba(255,255,255,0.06)'; u.fillRect(x, y + h - 0.5, w, 0.5);
  }
  function itemDetail(it, x, y, w) {
    U.text(IT.title(it), x, y, 7.5, IT.color(it), 'left', { bold: true, max: w });
    const L = IT.lines(it);
    for (let i = 0; i < L.length; i++) U.text(L[i], x, y + 10 + i * 8.5, 6, i === 0 ? '#b8b0c0' : '#e8e0d0', 'left', { max: w });
    return y + 10 + L.length * 8.5;
  }
  function allItems(P) { // 装備中＋持ち物
    const out = [];
    for (const k of H.D.items.slots) if (P.equip[k]) out.push({ it: P.equip[k], eq: k });
    P.bag.forEach((it, i) => out.push({ it, bag: i }));
    return out;
  }
  function confirmBox(o, text, onYes, yesLabel) { o.confirm = { text, onYes, yesLabel }; }
  function drawConfirm(o) {
    if (!o.confirm) return false;
    U.taps.length && 0;
    const r = midPanel(220, 70);
    const lines = U.wrap(o.confirm.text, 200, 7);
    lines.forEach((l, i) => U.text(l, r.x + 110, r.y + 16 + i * 10, 7, '#f0e8d8', 'center'));
    if (U.button(r.x + 24, r.y + 46, 76, 16, o.confirm.yesLabel || 'はい', { sfx: 'ok' })) { const f = o.confirm.onYes; o.confirm = null; f(); }
    else if (U.button(r.x + 120, r.y + 46, 76, 16, 'いいえ', { sfx: 'cancel' })) o.confirm = null;
    U.taps = [];
    return true;
  }
  function msg(o, text, col) { o.msg = { text, col: col || '#ffe8b0', t: 2.2 }; }
  function drawMsg(o, x, y) {
    if (!o.msg) return;
    o.msg.t -= 1 / 60;
    if (o.msg.t <= 0) { o.msg = null; return; }
    H.u.globalAlpha = Math.min(1, o.msg.t * 2);
    U.text(o.msg.text, x, y, 7, o.msg.col, 'center', { bold: true, stroke: 1.5 });
    H.u.globalAlpha = 1;
  }

  // ===================================================================== タイトル
  DEFS.title = {
    noBack: true, quiet: true,
    init(o) { o.has = !!H.save.get('slot_auto', null); },
    draw(o) {
      const u = H.u, t = o.t;
      const a = Math.min(1, t / 1.2);
      u.globalAlpha = a;
      // 題字
      const y = 50;
      u.save();
      u.shadowColor = 'rgba(255,190,90,0.9)'; u.shadowBlur = 8;
      U.text('灰都の灯守', 148, y, 30, '#fff1cf', 'center', { serif: true, bold: true, stroke: 2.5, strokeCol: '#3a2410', shadow: false });
      u.restore();
      U.text('２', 234, y + 4, 26, '#ffcf70', 'center', { serif: true, bold: true, stroke: 2.5, strokeCol: '#3a2410', shadow: false });
      U.text('― ASHEN CITY LAMPKEEPER II ―', 152, y + 24, 6.5, '#e0c898', 'center', { serif: true });
      u.globalAlpha = 1;
      if (t < 1.0) return;
      const bx = H.W / 2 - 55; let by = 120;
      if (o.has) { if (U.button(bx, by, 110, 18, 'つづきから', { size: 8, bold: true, sfx: 'ok' })) { if (PL().loadGame('auto')) { H.scene = 'game'; M.close(); } } by += 22; }
      if (U.button(bx, by, 110, 18, 'はじめから', { size: 8, bold: true, sfx: 'ok' })) {
        if (o.has) confirmBox(o, '前の記録は上書きされます。はじめからにしますか？', () => M.open('newgame'));
        else M.open('newgame');
      }
      by += 22;
      if (U.button(bx, by, 110, 18, '設定', { size: 8 })) M.open('settings');
      U.text('v1.0　Claude Code で制作', H.W - 4, H.H - 5, 5, 'rgba(230,220,200,0.5)', 'right');
      U.text('画面をタップ・クリックで操作', 4, H.H - 5, 5, 'rgba(230,220,200,0.5)', 'left');
      drawConfirm(o);
    },
  };
  DEFS.newgame = {
    init(o) { o.diff = 'normal'; o.pname = 'シオン'; },
    draw(o) {
      const r = midPanel(250, 150, '灯守の誓い');
      U.text('名前：' + o.pname, r.x + 20, r.y + 28, 8, '#f8f0e0', 'left', { bold: true });
      if (U.button(r.x + 150, r.y + 21, 80, 14, '名前を変える', { size: 6.5 })) {
        try { const n = window.prompt('主人公の名前（8文字まで）', o.pname); if (n && n.trim()) o.pname = n.trim().slice(0, 8); } catch (e) { }
      }
      U.text('難易度', r.x + 20, r.y + 48, 7, '#d8c8a8');
      const D = H.D.balance.difficulty;
      let y = r.y + 56;
      for (const k of ['easy', 'normal', 'hard']) {
        if (U.button(r.x + 20, y, 210, 15, D[k].name, { sel: o.diff === k, align: 'left', size: 7 })) o.diff = k;
        y += 17;
      }
      const desc = { easy: '倒れてもGを落とさない。敵の攻撃が少し弱い', normal: '倒れると所持金の10%を落とす', hard: '敵の攻撃が強く、落とし袋は3日で消える' }[o.diff];
      U.text(desc, r.x + 125, y + 2, 6, '#b0a8c0', 'center');
      if (U.button(r.x + 70, r.y + r.h - 20, 110, 15, '旅立つ', { bold: true, sfx: 'ok' })) {
        M.closeAll();
        M.open('intro', { name: o.pname, diff: o.diff });
      }
    },
  };
  const INTRO = [
    '灯環大陸ルミナ。\n六基の灯台が光の輪となって、この地を守ってきた。',
    '三百年前、六人の賢者は災厄「灰之王」を封じ、\nその力を六冊の魔法書に分けて地の底へ納めた。',
    'だが封印は年とともに綻び、\n灰の潮が滲み出した。木は歩き、骨は立ち上がる。',
    '灯守長エルダは最後の灯台を守りに向かい、\n灰に呑まれて消えた。',
    'ラントゥの灯台には、残光だけが揺れている。',
    '灯守見習いのあなたは、今日、旅に出る。\n六冊の書を集め、六基の灯台に再び火をともすために。',
  ];
  DEFS.intro = {
    noBack: true,
    draw(o) {
      const u = H.u, E = U.edges();
      u.fillStyle = '#05030a'; u.fillRect(E.L, E.T, E.W, E.H);
      const i = o.st.i || 0;
      const k = o.st.k || 0; o.st.k = k + 1 / 60;
      const a = Math.min(1, k / 0.8);
      u.globalAlpha = a;
      const lines = INTRO[i].split('\n');
      lines.forEach((l, j) => U.text(l, H.W / 2, H.H / 2 - (lines.length - 1) * 8 + j * 16, 8.5, '#e8dcc4', 'center', { serif: true }));
      u.globalAlpha = 1;
      U.text((i + 1) + '/' + INTRO.length + '　タップで進む', H.W / 2, H.H - 14, 5.5, 'rgba(200,190,170,0.6)', 'center');
      if (U.button(H.W - 50, 8, 40, 13, 'スキップ', { size: 6 })) return start(o);
      if ((U.taps.length || U.press.act || U.press.attack) && k > 0.4) {
        U.taps = [];
        if (i + 1 >= INTRO.length) return start(o);
        o.st.i = i + 1; o.st.k = 0; H.audio.sfx('menu');
      }
      function start(o) {
        H.P = IT.newPlayer(o.args.name, o.args.diff);
        PL().newState();
        M.closeAll();
        H.scene = 'game';
        PL().enterChurch('lantu');
        H.S.timers.push({ t: 1.0, fn: () => PL().say('司祭カルド', ['目覚めたか、' + H.P.name + '。', 'エルダが消えて、ラントゥの灯台は残光だけになった。', '東の枯れ根の坑道の奥に、腐蝕の書が眠っているという。', '書を取り戻せば、灯台は再び灯るはずだ。', '倒れても、この教会の灯がお前を守る。行きなさい、灯守よ。'], () => {
          PL().toast('ミナから帰還石を受け取った', '#c0e0c0');
          PL().toast('メニュー（≡）で装備・魔法・保存の確認ができる', '#c0d0ff');
        }) });
      }
    },
  };

  // ===================================================================== 会話
  DEFS.talk = {
    quiet: true,
    init(o) { o.i = 0; o.k = 0; },
    back(o) { next(o, true); },
    draw(o) {
      const u = H.u;
      const line = o.args.lines[o.i] || '';
      o.k += 1 / 60;
      const shown = Math.floor(o.k * 40);
      const x = 30, y = H.H - 62, w = H.W - 60, h = 54;
      U.panel(x, y, w, h);
      if (o.args.name) {
        const nw = U.measure(o.args.name, 7, true) + 16;
        U.panel(x + 8, y - 10, nw, 14, { noCorner: true });
        U.text(o.args.name, x + 8 + nw / 2, y - 3, 7, '#ffe0a0', 'center', { bold: true });
      }
      const lines = U.wrap(line.slice(0, shown), w - 24, 7.5);
      lines.forEach((l, i) => U.text(l, x + 12, y + 16 + i * 12, 7.5, '#f4ecdc'));
      if (shown >= line.length && Math.floor(performance.now() / 400) % 2) U.text('▼', x + w - 10, y + h - 8, 6, '#ffe0a0', 'center');
      if (U.taps.length || U.press.act || U.press.attack) { U.taps = []; next(o); }
    },
  };
  function next(o, skip) {
    const line = o.args.lines[o.i] || '';
    if (Math.floor(o.k * 40) < line.length && !skip) { o.k = 99; return; }
    o.i++; o.k = 0;
    if (o.i >= o.args.lines.length) { const f = o.args.then; M.close(); if (f) f(); }
  }

  // ===================================================================== 保存・灯台・ワープ
  DEFS.save = {
    draw(o) {
      const r = midPanel(220, 74, o.args.title || '記録');
      U.text('ここまでの旅を記録しますか？', r.x + 110, r.y + 30, 7, '#f0e8d8', 'center');
      if (U.button(r.x + 20, r.y + 48, 80, 16, '記録する', { sfx: 'ok' })) { PL().saveGame('auto'); PL().toast('記録した', '#c0ffc0'); M.close(); }
      if (U.button(r.x + 120, r.y + 48, 80, 16, 'やめる', { sfx: 'cancel' })) M.close();
    },
  };
  DEFS.lighthouse = {
    draw(o) {
      const P = H.P, rid = o.args.region, R = H.D.regions.list[rid];
      const lit = P.lit[rid];
      const lits = PL().litList().filter(r => r !== rid);
      const r = midPanel(240, 70 + (lit ? Math.max(1, lits.length) * 17 : 20), R.lighthouse);
      if (!lit) {
        const lines = ['灯は残光だけが細く揺れている。', H.D.dungeons.list[R.dungeon].name + 'の最深部の主を倒せば、', '再び灯がともるだろう。'];
        lines.forEach((l, i) => U.text(l, r.x + 120, r.y + 26 + i * 10, 6.5, '#d8d0e0', 'center'));
      } else {
        U.text('灯台の光が他の灯台へ道を結んでいる', r.x + 120, r.y + 24, 6.5, '#fff0c0', 'center');
        let y = r.y + 34;
        if (!lits.length) { U.text('（他に点火した灯台はまだない）', r.x + 120, y + 6, 6, '#a098a8', 'center'); y += 17; }
        for (const k of lits) {
          if (U.button(r.x + 30, y, 180, 15, H.D.regions.list[k].lighthouse + '（' + H.D.regions.list[k].name + '）へ', { sfx: 'tele' })) { M.close(); PL().travel({ kind: 'field', id: k }, 'lighthouse'); }
          y += 17;
        }
      }
      if (U.button(r.x + 20, r.y + r.h - 22, 90, 15, '記録する', { sfx: 'ok' })) { PL().saveGame('auto'); msg(o, '記録した'); }
      if (U.button(r.x + 130, r.y + r.h - 22, 90, 15, '閉じる', { sfx: 'cancel' })) M.close();
      drawMsg(o, r.x + 120, r.y - 8);
    },
  };
  DEFS.dungeonEntry = {
    draw(o) {
      const P = H.P, did = o.args.dungeon, D = H.D.dungeons.list[did];
      const lamps = (P.lamps[did] || []).slice().sort((a, b) => a - b);
      const r = midPanel(260, 92 + Math.ceil((lamps.length + 1) / 3) * 18, D.name);
      U.text('全' + D.floors + '階　推奨Lv' + D.lv[0] + '〜' + D.lv[1] + '　仕掛け：' + D.gimmickName, r.x + 130, r.y + 25, 6, '#d0c8d8', 'center');
      U.text(P.keys[did] ? '大扉の鍵：所持' : '大扉の鍵：未所持', r.x + 130, r.y + 35, 6, P.keys[did] ? '#ffe080' : '#908898', 'center');
      const opts = [1].concat(lamps);
      opts.forEach((f, i) => {
        const bx = r.x + 16 + (i % 3) * 78, by = r.y + 46 + Math.floor(i / 3) * 18;
        if (U.button(bx, by, 72, 15, f === 1 ? '1階から' : f + '階（灯の間）', { sfx: 'door' })) { M.close(); PL().travel({ kind: 'dungeon', id: did, floor: f }, f === 1 ? 'up' : 'warp'); }
      });
      if (U.button(r.x + 85, r.y + r.h - 20, 90, 15, 'やめる', { sfx: 'cancel' })) M.close();
    },
  };
  DEFS.warp = {
    draw(o) {
      const P = H.P, did = o.args.dungeon, D = H.D.dungeons.list[did];
      const lamps = (P.lamps[did] || []).slice().sort((a, b) => a - b).filter(f => f !== H.S.map.floor);
      const r = midPanel(240, 80 + Math.ceil((lamps.length + 1) / 3) * 18, 'ワープ盤');
      U.text('灯の結晶が淡く光っている', r.x + 120, r.y + 24, 6.5, '#a0f0ff', 'center');
      const opts = ['out'].concat(lamps);
      opts.forEach((f, i) => {
        const bx = r.x + 12 + (i % 3) * 74, by = r.y + 36 + Math.floor(i / 3) * 18;
        if (U.button(bx, by, 70, 15, f === 'out' ? '地上へ' : f + '階', { sfx: 'tele' })) {
          M.close();
          if (f === 'out') PL().travel({ kind: 'field', id: D.region }, 'dungeon');
          else PL().travel({ kind: 'dungeon', id: did, floor: f }, 'warp');
        }
      });
      if (U.button(r.x + 20, r.y + r.h - 20, 90, 15, '記録する', { sfx: 'ok' })) { PL().saveGame('auto'); msg(o, '記録した'); }
      if (U.button(r.x + 130, r.y + r.h - 20, 90, 15, '閉じる', { sfx: 'cancel' })) M.close();
      drawMsg(o, r.x + 120, r.y - 8);
    },
  };

  // ===================================================================== 施設
  function facHeader(o, title) {
    const npc = o.args.npc;
    if (bigPanel(o, title)) return true;
    if (npc) { npcPortrait(npc.spr, BIG.x + 8, BIG.y + 20); U.text(npc.name, BIG.x + 22, BIG.y + 60, 5.5, '#ffe0a0', 'center', { max: 40 }); }
    goldLine(BIG.x + BIG.w - 90, BIG.y + 24);
    return false;
  }
  const CX = BIG.x + 44, CW = BIG.w - 52; // 施設の内容の左端と幅

  DEFS.shop = {
    init(o) { o.tab = 'buy'; o.sel = -1; },
    draw(o) {
      const P = H.P, t = H.D.towns.list[o.args.town];
      if (facHeader(o, t.name + '　道具屋')) return;
      if (U.button(CX, BIG.y + 18, 50, 14, '買う', { sel: o.tab === 'buy' })) { o.tab = 'buy'; o.sel = -1; }
      if (U.button(CX + 54, BIG.y + 18, 50, 14, '売る', { sel: o.tab === 'sell' })) { o.tab = 'sell'; o.sel = -1; }
      const y0 = BIG.y + 38, lh = BIG.h - 46, lw = 190;
      if (o.tab === 'buy') {
        const list = t.shop;
        const i = U.list('shopbuy', CX, y0, lw, lh, list.length, 18, (i, x, y, w, h) => {
          const c = H.D.items.consumables[list[i]];
          if (o.sel === i) { H.u.fillStyle = 'rgba(214,176,104,0.22)'; H.u.fillRect(x, y, w, h); }
          U.icon(c.icon, x + 2, y + 1);
          U.text(c.name, x + 20, y + 9, 6.5, '#f0e8d8');
          U.text(Math.round(c.price * t.priceMul) + 'G', x + w - 30, y + 9, 6, '#ffe080', 'right');
          U.text('×' + (P.cons[list[i]] || 0), x + w - 4, y + 9, 5.5, '#a0a0b0', 'right');
        });
        if (i >= 0) o.sel = i;
        if (o.sel >= 0) {
          const id = list[o.sel], c = H.D.items.consumables[id], price = Math.round(c.price * t.priceMul);
          const dx = CX + lw + 8, dw = BIG.x + BIG.w - dx - 8;
          U.icon(c.icon, dx, y0 + 2, 2);
          U.text(c.name, dx + 36, y0 + 12, 8, '#fff0d0', 'left', { bold: true });
          U.wrap(c.desc, dw, 6.5).forEach((l, k) => U.text(l, dx, y0 + 44 + k * 9, 6.5, '#d8d0c8'));
          for (const [n, bx] of [[1, 0], [5, 50], [10, 100]]) {
            if (U.button(dx + bx, y0 + 80, 46, 16, '×' + n + '　' + price * n + 'G', { size: 5.5, disabled: P.gold < price * n, sfx: 'coin' })) { P.gold -= price * n; IT.addCons(P, id, n); msg(o, c.name + 'を' + n + '個買った'); }
          }
        }
      } else {
        const list = P.bag.map((it, i) => ({ it, i })).concat(Object.keys(P.mats).map(k => ({ mat: k })));
        const i = U.list('shopsell', CX, y0, lw, lh, list.length, 18, (i, x, y, w, h) => {
          const e = list[i];
          if (e.it) itemRow(e.it, x, y, w, h, o.sel === i, IT.value(e.it) + 'G');
          else { const m = H.D.items.materials[e.mat]; if (o.sel === i) { H.u.fillStyle = 'rgba(214,176,104,0.22)'; H.u.fillRect(x, y, w, h); } U.icon(m.icon, x + 2, y + 1); U.text(m.name + ' ×' + P.mats[e.mat], x + 20, y + 9, 6.5, m.boss ? '#ffc0ff' : '#d0e0d0', 'left', { max: w - 60 }); U.text(Math.floor(m.value / 2) + 'G', x + w - 4, y + 9, 6, '#ffe080', 'right'); }
        });
        if (i >= 0) o.sel = i;
        if (!list.length) U.text('売れる物がない', CX + lw / 2, y0 + 30, 7, '#a098a8', 'center');
        const e = list[o.sel];
        if (e) {
          const dx = CX + lw + 8, dw = BIG.x + BIG.w - dx - 8;
          if (e.it) {
            const yy = itemDetail(e.it, dx, y0 + 6, dw);
            if (U.button(dx, yy + 6, 80, 16, '売る　' + IT.value(e.it) + 'G', { sfx: 'coin' })) { P.gold += IT.value(e.it); P.bag.splice(e.i, 1); o.sel = -1; msg(o, '売却した'); }
          } else {
            const m = H.D.items.materials[e.mat], v = Math.floor(m.value / 2);
            U.text(m.name, dx, y0 + 8, 7.5, '#f0e8d8', 'left', { bold: true });
            U.text('鍛冶屋での強化にも使える', dx, y0 + 20, 6, '#b0a8b8');
            if (U.button(dx, y0 + 32, 70, 16, '1個　' + v + 'G', { sfx: 'coin' })) { P.gold += v; P.mats[e.mat]--; if (!P.mats[e.mat]) { delete P.mats[e.mat]; o.sel = -1; } }
            if (P.mats[e.mat] && U.button(dx + 74, y0 + 32, 70, 16, '全部　' + v * P.mats[e.mat] + 'G', { sfx: 'coin' })) { P.gold += v * P.mats[e.mat]; delete P.mats[e.mat]; o.sel = -1; }
          }
        }
      }
      drawMsg(o, H.W / 2, BIG.y + BIG.h - 8);
    },
  };

  DEFS.inn = {
    draw(o) {
      const P = H.P, t = H.D.towns.list[o.args.town];
      const r = midPanel(250, 110, t.inn);
      npcPortrait(o.args.npc && o.args.npc.spr, r.x + 10, r.y + 22);
      U.text('一晩 ' + t.innPrice + 'G。朝6時まで休めば', r.x + 46, r.y + 30, 7, '#f0e8d8');
      U.text('HP・MPが全快し、30分間「休息」状態になる。', r.x + 46, r.y + 41, 6.5, '#d0c8c0');
      U.text('（経験値+10%）', r.x + 46, r.y + 51, 6, '#c0b080');
      goldLine(r.x + 46, r.y + 64);
      if (U.button(r.x + 14, r.y + 82, 70, 16, '泊まる', { disabled: P.gold < t.innPrice, sfx: 'ok' })) {
        P.gold -= t.innPrice;
        if (P.clock >= 360) P.day++;
        P.clock = 360;
        const d = IT.derive(P); P.hp = d.maxHp; P.mp = d.maxMp;
        for (const k of ['poison', 'paralyze', 'freeze', 'blind', 'bleed']) delete P.status[k];
        P.rest = H.D.balance.restBuff.sec;
        H.S.night = false; H.S.weatherSet = false;
        PL().saveGame('auto');
        M.close();
        H.S.fade = 1; H.S.fadeDir = -1;
        H.audio.sfx('bell');
        PL().toast('ぐっすり眠った。朝6時（' + P.day + '日目）', '#ffe0a0');
        PL().toast('記録した', '#c0ffc0');
      }
      if (U.button(r.x + 90, r.y + 82, 70, 16, '記録だけ', { sfx: 'ok' })) { PL().saveGame('auto'); msg(o, '記録した'); }
      if (U.button(r.x + 166, r.y + 82, 70, 16, 'やめる', { sfx: 'cancel' })) M.close();
      drawMsg(o, r.x + 125, r.y - 8);
    },
  };

  DEFS.church = {
    draw(o) {
      const P = H.P, t = H.D.towns.list[o.args.town];
      if (drawConfirm(o)) return;
      if (o.st.diff) {
        const r = midPanel(240, 100, '難易度の変更');
        const D = H.D.balance.difficulty; let y = r.y + 24;
        for (const k of ['easy', 'normal', 'hard']) { if (U.button(r.x + 20, y, 200, 15, D[k].name, { sel: P.difficulty === k, align: 'left' })) { P.difficulty = k; msg(o, D[k].name + 'にした'); } y += 17; }
        if (U.button(r.x + 80, r.y + r.h - 20, 80, 15, '戻る', { sfx: 'cancel' })) o.st.diff = false;
        drawMsg(o, r.x + 120, r.y - 8);
        return;
      }
      const r = midPanel(250, 124, t.church);
      npcPortrait(o.args.npc && o.args.npc.spr, r.x + 10, r.y + 22);
      U.text(P.church === o.args.town ? 'ここがあなたの目覚める場所です。' : '灯の加護を、ここに結びますか？', r.x + 46, r.y + 30, 7, '#f0e8d8');
      U.text('復活地点：' + H.D.towns.list[P.church].name, r.x + 46, r.y + 42, 6.5, '#d0c8b0');
      let y = r.y + 58;
      if (U.button(r.x + 46, y, 180, 15, '祈る（復活地点にする）', { disabled: P.church === o.args.town, sfx: 'bell' })) { P.church = o.args.town; msg(o, '灯の加護を結んだ'); }
      y += 17;
      if (U.button(r.x + 46, y, 180, 15, '呪いを解く　' + t.curse + 'G', { disabled: !P.status.curse || P.gold < t.curse, sfx: 'holy' })) { P.gold -= t.curse; delete P.status.curse; msg(o, '呪いが解けた'); }
      y += 17;
      if (U.button(r.x + 46, y, 88, 15, '難易度の変更')) o.st.diff = true;
      if (U.button(r.x + 138, y, 88, 15, '去る', { sfx: 'cancel' })) M.close();
      drawMsg(o, r.x + 125, r.y - 8);
    },
  };

  DEFS.smith = {
    init(o) { o.tab = 'enh'; o.sel = -1; },
    draw(o) {
      const P = H.P, I = H.D.items;
      if (drawConfirm(o)) return;
      if (facHeader(o, '鍛冶屋')) return;
      if (U.button(CX, BIG.y + 18, 54, 14, '強化', { sel: o.tab === 'enh' })) { o.tab = 'enh'; o.sel = -1; }
      if (U.button(CX + 58, BIG.y + 18, 70, 14, '付与の移し替え', { sel: o.tab === 'tr', size: 6 })) { o.tab = 'tr'; o.sel = -1; o.src = null; o.aff = -1; }
      U.text('素材 ' + IT.matTotal(P) + '　ボス素材 ' + IT.bossMatTotal(P), CX + 200, BIG.y + 38, 6, '#c0d0c0', 'left');
      const y0 = BIG.y + 38, lh = BIG.h - 46, lw = 190;
      const list = allItems(P).filter(e => !e.it.unid);
      if (o.tab === 'enh') {
        const i = U.list('smith', CX, y0, lw, lh, list.length, 18, (i, x, y, w, h) => itemRow(list[i].it, x, y, w, h, o.sel === i, list[i].eq ? '装備中' : ''));
        if (i >= 0) o.sel = i;
        const e = list[o.sel];
        if (e) {
          const it = e.it, dx = CX + lw + 8, dw = BIG.x + BIG.w - dx - 8;
          let yy = itemDetail(it, dx, y0 + 18, dw);
          const plus = it.plus || 0;
          if (plus >= 9) { U.text('これ以上は鍛えられない', dx, yy + 8, 7, '#ffd080'); }
          else {
            const c = I.enhance[plus];
            U.text('+' + plus + ' → +' + (plus + 1) + '　（性能+' + Math.round(I.enhanceStep * 100) + '%）', dx, yy + 6, 6.5, '#ffe0a0');
            U.text(c.g + 'G　素材' + c.mat + '個' + (c.boss ? '　ボス素材' + c.boss : '') + '　成功率' + Math.round(c.rate * 100) + '%', dx, yy + 16, 6, '#d0c8c0', 'left', { max: dw });
            const ok = P.gold >= c.g && IT.matTotal(P) >= c.mat && (!c.boss || IT.bossMatTotal(P) >= c.boss);
            if (U.button(dx, yy + 26, 90, 16, '鍛える', { disabled: !ok, sfx: 'metal' })) {
              P.gold -= c.g; IT.spendMats(P, c.mat); if (c.boss) IT.spendBossMat(P);
              if (Math.random() < c.rate) { it.plus = plus + 1; msg(o, '成功！ ' + IT.title(it), '#ffe060'); H.audio.sfx('levelup'); }
              else { msg(o, '失敗……素材とGは失われた', '#ff9090'); H.audio.sfx('error'); }
            }
          }
        }
      } else {
        const T = I.transfer;
        if (!o.src) {
          U.text('① 効果を取り出す装備を選ぶ（取り出した装備は失われる）', CX + lw + 8, y0 + 10, 6, '#d0c8c0', 'left', { max: BIG.x + BIG.w - CX - lw - 16 });
          const l2 = list.filter(e => e.it.affixes.length && !e.it.legend && !e.eq);
          const i = U.list('tr1', CX, y0, lw, lh, l2.length, 18, (i, x, y, w, h) => itemRow(l2[i].it, x, y, w, h, false, l2[i].it.affixes.length + '効果'));
          if (!l2.length) U.text('取り出せる装備がない（持ち物のみ）', CX + lw / 2, y0 + 30, 6.5, '#a098a8', 'center');
          if (i >= 0) { o.src = l2[i]; o.aff = -1; }
        } else if (o.aff < 0) {
          U.text('② 移す効果を選ぶ', CX, y0 + 6, 7, '#ffe0a0');
          o.src.it.affixes.forEach((a, k) => { if (U.button(CX, y0 + 16 + k * 18, 180, 15, IT.affixText(a), { align: 'left' })) o.aff = k; });
          if (U.button(CX, BIG.y + BIG.h - 22, 60, 15, '戻る', { sfx: 'cancel' })) o.src = null;
        } else {
          const aff = o.src.it.affixes[o.aff];
          U.text('③ 移し先の装備を選ぶ：' + IT.affixText(aff), CX, y0 + 4, 6.5, '#ffe0a0');
          const l3 = list.filter(e => e.it !== o.src.it && e.it.affixes.length < 4 && !e.it.affixes.some(a => a.id === aff.id));
          const i = U.list('tr3', CX, y0 + 12, lw, lh - 30, l3.length, 18, (i, x, y, w, h) => itemRow(l3[i].it, x, y, w, h, false, Math.round(T.rates[l3[i].it.affixes.length] * 100) + '%'));
          U.text(T.g + 'G　素材' + T.mat + '個', CX + lw + 10, y0 + 20, 6.5, '#d0c8c0');
          if (i >= 0) {
            const tgt = l3[i], rate = T.rates[tgt.it.affixes.length];
            const ok = P.gold >= T.g && IT.matTotal(P) >= T.mat;
            if (!ok) msg(o, 'Gか素材が足りない', '#ff9090');
            else confirmBox(o, IT.title(tgt.it) + 'に「' + IT.affixText(aff) + '」を移す（成功率' + Math.round(rate * 100) + '%）。' + IT.title(o.src.it) + 'は失われる。', () => {
              P.gold -= T.g; IT.spendMats(P, T.mat);
              const bi = P.bag.indexOf(o.src.it); if (bi >= 0) P.bag.splice(bi, 1);
              if (Math.random() < rate) { tgt.it.affixes.push(Object.assign({}, aff)); msg(o, '成功！', '#ffe060'); H.audio.sfx('levelup'); }
              else { msg(o, '失敗……効果は霧散した', '#ff9090'); H.audio.sfx('error'); }
              o.src = null; o.aff = -1;
            }, '移す');
          }
          if (U.button(CX, BIG.y + BIG.h - 22, 60, 15, '戻る', { sfx: 'cancel' })) o.aff = -1;
        }
      }
      drawMsg(o, H.W / 2, BIG.y + BIG.h - 8);
    },
  };

  DEFS.library = {
    draw(o) {
      const P = H.P;
      if (facHeader(o, '魔法書庫')) return;
      U.text('魔法の書', CX, BIG.y + 26, 7.5, '#ffe0a0', 'left', { bold: true });
      const Bk = H.D.dungeons.books;
      let i = 0;
      for (const k in Bk) {
        const x = CX + (i % 3) * 104, y = BIG.y + 34 + Math.floor(i / 3) * 34;
        const have = P.books[k], read = P.read[k];
        H.u.fillStyle = 'rgba(0,0,0,0.3)'; U.rr(H.u, x, y, 100, 30, 2); H.u.fill();
        U.icon('i_book_' + k, x + 2, y + 2, 1, have ? 1 : 0.25);
        U.text(have ? Bk[k].name : '？？？の書', x + 20, y + 8, 6.5, have ? H.D.magic.elements[k].col : '#706878');
        if (read) U.text('解読済　熟練' + P.prof[k], x + 20, y + 20, 5.5, '#c0c0c0');
        else if (have) { if (U.button(x + 20, y + 15, 50, 12, '解読する', { size: 6, sfx: 'holy' })) { P.read[k] = true; PL().toast(Bk[k].name + 'を解読した！　魔法を覚えた（メニュー→魔法でセット）', '#fff0a0'); H.audio.sfx('levelup'); } }
        else U.text('ダンジョンの最深部に眠る', x + 20, y + 20, 5, '#706878');
        i++;
      }
      const U2 = H.D.balance.mpUpgrade;
      const cost = U2.base + U2.inc * P.mpUp;
      const y = BIG.y + 112;
      U.text('MP上限の強化', CX, y, 7.5, '#ffe0a0', 'left', { bold: true });
      U.text('魔力の器を広げる。MP上限+' + U2.step + '（現在 +' + P.mpUp * U2.step + '）　費用 ' + cost + 'G＋ボス素材' + U2.mat, CX, y + 12, 6, '#d0c8c0');
      if (U.button(CX, y + 20, 80, 15, '強化する', { disabled: P.gold < cost || IT.bossMatTotal(P) < U2.mat, sfx: 'holy' })) { P.gold -= cost; IT.spendBossMat(P); P.mpUp++; msg(o, 'MP上限が' + U2.step + '上がった', '#a0c0ff'); }
      U.text('熟練度：魔法を使うほど上がる。300で上位魔法、1000で奥義が解放され、奥義はMP−20%', CX, y + 46, 5.5, '#a8a0b0', 'left', { max: CW });
      U.text('杖以外の武器では魔法威力70%', CX, y + 56, 5.5, '#a8a0b0');
      drawMsg(o, H.W / 2, BIG.y + BIG.h - 8);
    },
  };

  function identifyMenu(o, lens) {
    const P = H.P;
    const list = P.bag.map((it, i) => ({ it, i })).filter(e => e.it.unid);
    const i = U.list('ident', CX, BIG.y + 38, 200, BIG.h - 46, list.length, 18, (i, x, y, w, h) => itemRow(list[i].it, x, y, w, h, false, lens ? '' : list[i].it.lv * H.D.items.identifyCostPerLv + 'G'));
    if (!list.length) U.text('未鑑定品は持っていない', CX + 100, BIG.y + 70, 7, '#a098a8', 'center');
    if (i >= 0) {
      const it = list[i].it, cost = lens ? 0 : it.lv * H.D.items.identifyCostPerLv;
      if (lens) { if (!(P.cons.lens > 0)) { msg(o, '虫眼鏡がない', '#ff9090'); return; } P.cons.lens--; if (!P.cons.lens) delete P.cons.lens; }
      else if (P.gold < cost) { msg(o, 'Gが足りない', '#ff9090'); return; }
      else P.gold -= cost;
      delete it.unid; o.last = it;
      H.audio.sfx(it.rarity >= 3 ? 'rare' : 'ok');
      if (lens) { M.close(); PL().toast('鑑定した：' + IT.title(it), IT.color(it)); return; }
    }
    if (o.last) itemDetail(o.last, CX + 210, BIG.y + 44, BIG.x + BIG.w - CX - 220);
    drawMsg(o, H.W / 2, BIG.y + BIG.h - 8);
  }
  DEFS.appraise = { draw(o) { if (facHeader(o, '鑑定所')) return; U.text('未鑑定品を鑑定する（Lv×20G）', CX, BIG.y + 28, 7, '#e0d8c8'); identifyMenu(o, false); } };
  DEFS.identify = { draw(o) { if (bigPanel(o, '鑑定の虫眼鏡')) return; U.text('鑑定する品を選ぶ', CX, BIG.y + 28, 7, '#e0d8c8'); identifyMenu(o, true); } };

  DEFS.arena = {
    draw(o) {
      const P = H.P, A = H.D.towns.arena;
      const r = midPanel(260, 120, 'ザム＝カル闘技場');
      npcPortrait(o.args.npc && o.args.npc.spr, r.x + 10, r.y + 22);
      const night = P.clock >= 1080 || P.clock < 360;
      const rk = A.ranks[P.arena.rank];
      U.text('称号：' + rk.name + '　勝利数 ' + P.arena.wins, r.x + 46, r.y + 28, 7, '#ffe0a0');
      const nx = A.ranks[P.arena.rank + 1];
      U.text(nx ? '次の称号「' + nx.name + '」まで あと' + (nx.need - P.arena.wins) + '勝' : '最高位に到達している', r.x + 46, r.y + 40, 6, '#d0c8c0');
      U.text(night ? '夜の部が開いている。参加費 ' + A.fee + 'G、3連戦' : '闘技場は夜（18時〜6時）だけ開く', r.x + 46, r.y + 54, 6.5, night ? '#f0e8d8' : '#a098a8');
      U.text('1勝ごとに賞金 ' + rk.win + 'G', r.x + 46, r.y + 65, 6, '#ffe080');
      if (U.button(r.x + 40, r.y + 88, 80, 16, '挑む', { disabled: !night || P.gold < A.fee, sfx: 'ok' })) { P.gold -= A.fee; P.arenaRun = { round: 0 }; M.close(); PL().travel({ kind: 'arena', id: 'pit' }, 'start'); }
      if (U.button(r.x + 140, r.y + 88, 80, 16, 'やめる', { sfx: 'cancel' })) M.close();
    },
  };

  DEFS.board = {
    draw(o) {
      const P = H.P, Q = H.D.towns.quests;
      if (facHeader(o, '依頼掲示板')) return;
      U.text('受けている依頼（最大3件）', CX, BIG.y + 26, 7, '#ffe0a0', 'left', { bold: true });
      let y = BIG.y + 34;
      for (const q of P.quests.slice()) {
        const have = questHave(q);
        const done = have >= q.n;
        U.text(questName(q) + '　' + Math.min(have, q.n) + '/' + q.n + '　報酬 ' + q.g + 'G' + (q.item ? '＋' + H.D.items.consumables[q.item].name + '×' + q.qty : ''), CX, y + 7, 6.5, done ? '#a0ff90' : '#e0d8c8', 'left', { max: CW - 100 });
        if (done && U.button(CX + CW - 92, y, 44, 14, '報告', { sfx: 'coin' })) {
          if (q.type === 'deliver') { if (H.D.items.materials[q.target]) { P.mats[q.target] -= q.n; if (!P.mats[q.target]) delete P.mats[q.target]; } else { P.cons[q.target] -= q.n; if (!P.cons[q.target]) delete P.cons[q.target]; } }
          P.gold += q.g; if (q.item) IT.addCons(P, q.item, q.qty);
          P.quests.splice(P.quests.indexOf(q), 1); P.questDone++;
          PL().gainExp(Math.floor(q.g * 0.5));
          msg(o, '依頼達成！ +' + q.g + 'G', '#ffe060');
        }
        if (U.button(CX + CW - 44, y, 40, 14, '破棄', { size: 6, sfx: 'cancel' })) P.quests.splice(P.quests.indexOf(q), 1);
        y += 16;
      }
      if (!P.quests.length) { U.text('（なし）', CX, y + 7, 6.5, '#908898'); y += 16; }
      y = Math.max(y, BIG.y + 88);
      U.text('新しい依頼', CX, y + 4, 7, '#ffe0a0', 'left', { bold: true });
      const avail = Q.map((q, i) => Object.assign({ qid: i }, q)).filter(q => (!q.region || P.seen[q.region]) && !P.quests.some(a => a.qid === q.qid));
      const i = U.list('board', CX, y + 12, CW, BIG.y + BIG.h - y - 18, avail.length, 16, (i, x, yy, w, h) => {
        const q = avail[i];
        U.text(questName(q) + '　×' + q.n, x + 2, yy + 8, 6.5, '#e8e0d0', 'left', { max: w - 120 });
        U.text(q.g + 'G' + (q.item ? '＋' + H.D.items.consumables[q.item].name : ''), x + w - 50, yy + 8, 6, '#ffe080', 'right');
        H.u.fillStyle = 'rgba(214,176,104,0.3)'; U.rr(H.u, x + w - 44, yy + 2, 40, 12, 2); H.u.fill();
        U.text('受ける', x + w - 24, yy + 8, 6, '#fff', 'center');
      });
      if (i >= 0) {
        if (P.quests.length >= 3) msg(o, '依頼は3件までしか受けられない', '#ff9090');
        else { const q = avail[i]; P.quests.push({ qid: q.qid, type: q.type, target: q.target, n: q.n, g: q.g, item: q.item, qty: q.qty, have: 0, day: P.day }); msg(o, '依頼を受けた'); }
      }
      drawMsg(o, H.W / 2, BIG.y + BIG.h - 8);
    },
  };
  function questName(q) {
    if (q.type === 'hunt') return '討伐：' + H.D.monsters.list[q.target].name;
    const n = H.D.items.materials[q.target] ? H.D.items.materials[q.target].name : H.D.items.consumables[q.target].name;
    return '納品：' + n;
  }
  function questHave(q) {
    const P = H.P;
    if (q.type === 'hunt') return q.have;
    return H.D.items.materials[q.target] ? (P.mats[q.target] || 0) : (P.cons[q.target] || 0);
  }

  // ===================================================================== メインメニュー
  const TABS = [['equip', '装備'], ['items', '道具'], ['status', '能力'], ['party', 'パーティ'], ['quest', '依頼'], ['beast', '図鑑'], ['settings', '設定']];
  DEFS.main = {
    keepBelow: false,
    init(o) { o.tab = 'equip'; o.slot = 'weapon'; o.sel = -1; o.mode = 'slot'; },
    draw(o) {
      if (drawConfirm(o)) return;
      if (bigPanel(o, null)) return;
      const P = H.P;
      // 左のタブ
      TABS.forEach(([k, n], i) => { if (U.button(BIG.x + 6, BIG.y + 8 + i * 17, 40, 15, n, { sel: o.tab === k, bold: o.tab === k })) { o.tab = k; o.sel = -1; } });
      U.text(P.name, BIG.x + 26, BIG.y + 150, 6.5, '#f0e0c0', 'center', { bold: true });
      U.text('Lv ' + P.lv, BIG.x + 26, BIG.y + 160, 6.5, '#ffe0a0', 'center');
      U.text(H.fmt(P.gold) + 'G', BIG.x + 26, BIG.y + 170, 5.5, '#ffe080', 'center');
      const pt = Math.floor(P.playTime / 60);
      U.text(Math.floor(pt / 60) + '時間' + (pt % 60) + '分', BIG.x + 26, BIG.y + 180, 5, '#a098a8', 'center');
      U.text('灯 ' + PL().litList().length + '/6', BIG.x + 26, BIG.y + 190, 5.5, '#fff0b0', 'center');
      const x0 = BIG.x + 52, y0 = BIG.y + 8, w = BIG.w - 76, h = BIG.h - 14;
      H.u.fillStyle = 'rgba(214,176,104,0.4)'; H.u.fillRect(x0 - 3, y0, 0.5, h);
      TABV[o.tab](o, x0, y0, w, h);
      drawMsg(o, H.W / 2, BIG.y + BIG.h - 6);
    },
  };
  const TABV = {};
  TABV.equip = function (o, x0, y0, w, h) {
    const P = H.P, d = IT.derive(P), I = H.D.items;
    // 装備欄
    const sw = 130;
    I.slots.forEach((k, i) => {
      const y = y0 + i * 19, it = P.equip[k];
      const sel = o.slot === k;
      const u = H.u;
      u.fillStyle = sel ? 'rgba(214,176,104,0.25)' : 'rgba(0,0,0,0.25)'; U.rr(u, x0, y, sw, 17, 2); u.fill();
      U.text(I.slotNames[k], x0 + 3, y + 5, 5, '#b0a080');
      if (it) { U.icon(IT.icon(it), x0 + 2, y + 1, 1); U.text(IT.title(it), x0 + 20, y + 11, 6, IT.color(it), 'left', { max: sw - 22 }); }
      else U.text('―', x0 + 20, y + 11, 6, '#605868');
      if (U.tapIn(x0, y, sw, 17)) { H.audio.sfx('menu'); if (o.slot === k && it) { o.mode = 'eq'; } else { o.slot = k; o.mode = 'slot'; o.sel = -1; } }
    });
    // 能力
    const sy = y0 + 8 * 19 + 2;
    U.text('攻' + d.atk + '　魔' + d.mag + '　防' + d.def, x0 + 2, sy + 4, 6, '#f0e0c0');
    U.text('会心' + d.crit + '%　速' + d.spd + '%' + (d.elem ? '　' + H.D.magic.elements[d.elem].name.split('・')[0] : ''), x0 + 2, sy + 13, 6, '#d0c8c0');
    U.text('持ち物 ' + P.bag.length + '/100', x0 + 2, sy + 22, 5.5, '#a098a8');
    // 持ち物（その部位）
    const lx = x0 + sw + 6, lw = w - sw - 6;
    const want = o.slot.startsWith('acc') ? 'acc' : o.slot;
    const list = P.bag.map((it, i) => ({ it, i })).filter(e => e.it.slot === want).sort((a, b) => b.it.lv - a.it.lv || b.it.rarity - a.it.rarity);
    const lh = 92;
    U.text(I.slotNames[o.slot] + 'の候補 ' + list.length, lx, y0 + 4, 6, '#ffe0a0');
    const i = U.list('eqbag', lx, y0 + 9, lw, lh, list.length, 18, (i, x, y, ww, hh) => itemRow(list[i].it, x, y, ww, hh, o.mode === 'bag' && o.sel === list[i].i, IT.diffText(P, list[i].it)));
    if (i >= 0) { o.sel = list[i].i; o.mode = 'bag'; }
    if (!list.length) U.text('なし', lx + lw / 2, y0 + 40, 6.5, '#706878', 'center');
    // 詳細
    const dy = y0 + lh + 13;
    H.u.fillStyle = 'rgba(0,0,0,0.3)'; U.rr(H.u, lx, dy, lw, h - lh - 13, 2); H.u.fill();
    const it = o.mode === 'bag' ? P.bag[o.sel] : o.mode === 'eq' ? P.equip[o.slot] : P.equip[o.slot];
    if (it) {
      const yy = itemDetail(it, lx + 4, dy + 7, lw - 70);
      if (o.mode === 'bag') {
        if (U.button(lx + lw - 62, dy + 4, 58, 15, '装備する', { sfx: 'ok' })) { const err = IT.equip(P, o.sel, o.slot); if (err) msg(o, err, '#ff9090'); else { o.mode = 'slot'; o.sel = -1; H.S.der = IT.derive(P); } }
        if (U.button(lx + lw - 62, dy + 22, 58, 15, '捨てる', { sfx: 'cancel' })) { const idx = o.sel; confirmBox(o, IT.title(it) + 'を捨てますか？', () => { P.bag.splice(idx, 1); o.sel = -1; o.mode = 'slot'; }); }
      } else if (P.equip[o.slot]) {
        if (U.button(lx + lw - 62, dy + 4, 58, 15, '外す', { sfx: 'cancel' })) { const err = IT.unequip(P, o.slot); if (err) msg(o, err, '#ff9090'); H.S.der = IT.derive(P); }
      }
    } else U.text('部位を選ぶと持ち物から装備できる', lx + 6, dy + 10, 6, '#908898');
  };
  TABV.items = function (o, x0, y0, w, h) {
    const P = H.P, C = H.D.items.consumables;
    const ids = Object.keys(C).filter(k => P.cons[k] > 0);
    U.text('道具', x0, y0 + 4, 7, '#ffe0a0', 'left', { bold: true });
    const lw = 150;
    const i = U.list('items', x0, y0 + 10, lw, 110, ids.length, 18, (i, x, y, ww, hh) => {
      const c = C[ids[i]];
      if (o.sel === ids[i]) { H.u.fillStyle = 'rgba(214,176,104,0.22)'; H.u.fillRect(x, y, ww, hh); }
      U.icon(c.icon, x + 2, y + 1); U.text(c.name, x + 20, y + 9, 6.5, '#f0e8d8'); U.text('×' + P.cons[ids[i]], x + ww - 4, y + 9, 6, '#d0c8c0', 'right');
    });
    if (i >= 0) o.sel = ids[i];
    // ショートカット
    U.text('ショートカット', x0, y0 + 128, 6.5, '#ffe0a0');
    for (let k = 0; k < 4; k++) {
      const id = P.shortcuts[k], bx = x0 + k * 37;
      H.u.fillStyle = 'rgba(0,0,0,0.35)'; U.rr(H.u, bx, y0 + 134, 34, 22, 2); H.u.fill();
      if (id) { U.icon(C[id].icon, bx + 9, y0 + 137); U.text(P.cons[id] || 0, bx + 31, y0 + 151, 5, '#fff', 'right'); }
      U.text(k + 1, bx + 3, y0 + 138, 5, '#c0ffc0');
      if (U.tapIn(bx, y0 + 134, 34, 22) && o.sel && C[o.sel]) { P.shortcuts[k] = o.sel; H.audio.sfx('ok'); msg(o, C[o.sel].name + 'を枠' + (k + 1) + 'にセット'); }
    }
    U.text('道具を選んで枠をタップでセット', x0, y0 + 164, 5.5, '#908898');
    // 詳細と使用
    const dx = x0 + lw + 8, dw = w - lw - 8;
    if (o.sel && C[o.sel] && P.cons[o.sel] > 0) {
      const c = C[o.sel];
      U.icon(c.icon, dx, y0 + 6, 1.5);
      U.text(c.name, dx + 28, y0 + 16, 7.5, '#fff0d0', 'left', { bold: true });
      U.wrap(c.desc, dw, 6).forEach((l, k) => U.text(l, dx, y0 + 38 + k * 9, 6, '#d8d0c8'));
      const usable = c.hp || c.mp || c.cure || c.torch || c.warp || c.rest || c.identify;
      if (usable && U.button(dx, y0 + 60, 60, 15, '使う', { sfx: 'ok' })) {
        const id = o.sel;
        if (c.identify) { M.open('identify', { lens: true }); return; }
        if (c.warp) { const S = H.S; if ((S.loc.kind === 'boss' && S.bossDoorClosed) || S.loc.kind === 'arena') { msg(o, 'ここでは使えない', '#ff9090'); return; } M.close(); PL().finishUse(id); return; }
        if (c.rest && (H.S.map.kind !== 'field')) { msg(o, 'フィールドでしか使えない', '#ff9090'); return; }
        PL().finishUse(id);
        if (!P.cons[id]) o.sel = null;
      }
    } else U.text('道具を選ぶ', dx, y0 + 20, 6.5, '#908898');
    // 素材
    const my = y0 + 84;
    U.text('素材', dx, my, 7, '#ffe0a0', 'left', { bold: true });
    const mats = Object.keys(P.mats);
    U.list('mats', dx, my + 6, dw, h - 92, mats.length, 13, (i, x, y, ww, hh) => {
      const m = H.D.items.materials[mats[i]];
      U.icon(m.icon, x, y - 2, 0.8); U.text(m.name, x + 15, y + 6.5, 6, m.boss ? '#ffc0ff' : '#d0e0d0'); U.text('×' + P.mats[mats[i]], x + ww - 4, y + 6.5, 6, '#c0c0c0', 'right');
    });
    if (!mats.length) U.text('なし', dx + 4, my + 14, 6, '#706878');
  };
  TABV.magic = function (o, x0, y0, w, h) {
    const P = H.P, MG = H.D.magic;
    // 熟練度
    let i = 0;
    for (const el in MG.elements) {
      const x = x0 + (i % 3) * 98, y = y0 + 2 + Math.floor(i / 3) * 14;
      const E = MG.elements[el];
      U.text(E.name.split('・')[0], x, y + 5, 6, P.read[el] ? E.col : '#605868', 'left', { bold: true });
      if (P.read[el]) { U.bar(x + 22, y + 3, 50, 3, Math.min(P.prof[el], 1000), 1000, E.col, null, { marks: [0.3] }); U.text(P.prof[el], x + 76, y + 5, 5, '#c0c0c0'); }
      else U.text(P.books[el] ? '未解読（書庫で読む）' : '書を持っていない', x + 22, y + 5, 5, '#605868');
      i++;
    }
    // 呪文一覧
    const ids = Object.keys(MG.list).filter(k => P.read[MG.list[k].elem]);
    const known = IT.spellList(P);
    const lw = 170, ly = y0 + 32;
    const t = U.list('spells', x0, ly, lw, h - 34, ids.length, 18, (i, x, y, ww, hh) => {
      const s = MG.list[ids[i]], ok = known.includes(ids[i]);
      if (o.sel === ids[i]) { H.u.fillStyle = 'rgba(214,176,104,0.22)'; H.u.fillRect(x, y, ww, hh); }
      H.spr(H.u, 'mg_' + s.elem + '_' + s.tier, 0, x + 2, y + 1, false, ok ? 1 : 0.3);
      U.text(s.name, x + 20, y + 9, 6.5, ok ? '#f0e8d8' : '#605868');
      U.text(ok ? 'MP' + IT.spellMp(P, ids[i]) : '熟練' + MG.unlock[s.tier], x + ww - 4, y + 9, 5.5, ok ? '#a0c0ff' : '#605868', 'right');
    });
    if (t >= 0) o.sel = ids[t];
    if (!ids.length) U.text('魔法の書を手に入れ、街の魔法書庫で解読しよう', x0 + 4, ly + 12, 6, '#908898');
    // セット
    const dx = x0 + lw + 8, dw = w - lw - 8;
    for (let s = 0; s < 2; s++) {
      U.text('セット' + (s + 1) + (P.set === s ? '（使用中）' : ''), dx, ly + 3 + s * 30, 6, P.set === s ? '#ffe0a0' : '#b0a8b8');
      for (let k = 0; k < 3; k++) {
        const bx = dx + k * 34, by = ly + 8 + s * 30, id = P.slots[s][k];
        H.u.fillStyle = 'rgba(0,0,0,0.35)'; U.rr(H.u, bx, by, 30, 18, 2); H.u.fill();
        if (id) { const sp = MG.list[id]; H.spr(H.u, 'mg_' + sp.elem + '_' + sp.tier, 0, bx + 7, by + 1); }
        U.text(k + 1, bx + 2, by + 4, 5, '#c0c8ff');
        if (U.tapIn(bx, by, 30, 18)) {
          if (o.sel && known.includes(o.sel)) { for (const ss of P.slots) for (let q = 0; q < 3; q++) if (ss[q] === o.sel) ss[q] = null; P.slots[s][k] = o.sel; H.audio.sfx('ok'); }
          else if (id) { P.slots[s][k] = null; H.audio.sfx('cancel'); }
        }
      }
    }
    if (o.sel) {
      const s = MG.list[o.sel];
      U.text(s.name + '　' + MG.elements[s.elem].name, dx, ly + 70, 7, MG.elements[s.elem].col, 'left', { bold: true });
      U.text('詠唱' + s.cast + '秒　再使用' + s.cd + '秒', dx, ly + 80, 5.5, '#c0b8c8');
      U.wrap(s.desc, dw, 6).forEach((l, k) => U.text(l, dx, ly + 90 + k * 8.5, 6, '#e0d8d0'));
      U.text('枠をタップでセット／外す', dx, y0 + h - 6, 5.5, '#908898');
    }
  };
  TABV.status = function (o, x0, y0, w, h) {
    const P = H.P, d = IT.derive(P);
    U.text(P.name + '　Lv ' + P.lv, x0, y0 + 6, 8, '#ffe8c0', 'left', { bold: true });
    const need = IT.expNeed(P.lv);
    U.bar(x0, y0 + 14, 90, 3, P.exp, need, '#c0a0ff');
    U.text('次まで ' + Math.max(0, need - P.exp), x0 + 94, y0 + 15.5, 5.5, '#c0b0e0');
    U.text('自由ポイント ' + P.points, x0, y0 + 28, 7, P.points ? '#ffe060' : '#a098a8', 'left', { bold: true });
    const names = { str: '力（攻撃）', dex: '技（会心）', int: '知（魔力・MP回復）', vit: '体（HP・防御）', agi: '速（移動・攻速・回避）', luk: '運（会心・ドロップ）' };
    let y = y0 + 38;
    for (const k in names) {
      U.text(names[k], x0, y + 6, 6.5, '#e0d8c8');
      U.text(d.stats[k], x0 + 100, y + 6, 7, '#fff', 'right', { bold: true });
      if (P.points > 0 && U.button(x0 + 106, y, 16, 12, '+', { sfx: 'ok' })) { P.base[k]++; P.points--; H.S.der = IT.derive(P); }
      y += 15;
    }
    const sx = x0 + 150;
    const rows = [['最大HP', d.maxHp], ['最大MP', d.maxMp], ['最大スタミナ', d.maxSt], ['攻撃力', d.atk], ['魔力', d.mag + '（×' + d.magMul + '）'], ['防御力', d.def], ['会心率', d.crit + '%'], ['移動速度', '+' + d.spd + '%'], ['状態異常耐性', d.resist + '%'], ['吸収', d.drain + '%'], ['灰除け', d.ashguard + '%']];
    rows.forEach((r, i) => { U.text(r[0], sx, y0 + 8 + i * 10, 6, '#c8c0b8'); U.text(r[1], sx + 100, y0 + 8 + i * 10, 6, '#fff', 'right'); });
    // 武器熟練
    const wy = y0 + 124;
    U.text('武器の熟練と武技', sx, wy, 6.5, '#ffe0a0', 'left', { bold: true });
    const wt = d.wtype;
    if (wt) {
      const sk = H.D.balance.skills[wt];
      U.text(H.D.items.weapons[wt].name + '　熟練 ' + P.wprof[wt], sx, wy + 10, 6, '#e0d8c8');
      sk.forEach((s, i) => U.text((P.wprof[wt] >= s.need ? '◆' : '◇') + s.name + '（' + s.need + '）' + s.desc, sx, wy + 20 + i * 9, 5.5, P.wprof[wt] >= s.need ? '#ffe0a0' : '#706878', 'left', { max: w - 150 }));
    }
  };
  TABV.party = function (o, x0, y0, w, h) {
    const P = H.P, PA = H.Party;
    PA.ensure();
    U.text('パーティー', x0 + 2, y0 + 5, 7, '#ffe0a0', 'left', { bold: true });
    U.text('先頭の1人だけ操作でき、後ろの2人は自動で戦います。「ターン」ボタンで先頭を入れ替えます。', x0 + 2, y0 + 15, 5, '#a098a8');
    const spritesOf = id => id === 'hero' ? 'pl_idle_down' : 'ally_idle_' + id + '_down';
    PA.ids.forEach((id, i) => {
      const d = PA.defs[id], y = y0 + 22 + i * 56, has = PA.has(id);
      H.u.fillStyle = 'rgba(0,0,0,0.28)'; U.rr(H.u, x0, y, w - 4, 52, 3); H.u.fill();
      if (!has) {
        U.text('？？？（' + d.job + '）', x0 + 10, y + 17, 8, '#706878', 'left', { bold: true });
        U.text('物語を進めると、仲間に加わります。', x0 + 10, y + 32, 6, '#807888');
        return;
      }
      const pos = P.order.indexOf(id);
      H.spr(H.u, spritesOf(id), 0, x0 + 6, y + 8);
      U.text(PA.nameOf(id), x0 + 28, y + 9, 7.5, d.col, 'left', { bold: true });
      U.text(d.job + '　Lv ' + P.lv + (pos === 0 ? '　【先頭】' : '　' + (pos + 1) + '番目'), x0 + 28, y + 19, 5.5, pos === 0 ? '#ffe0a0' : '#c8c0d0');
      PA.skillsOf(id).forEach((s, j) => {
        const sx = x0 + 26 + j * ((w - 34) / 3), sy = y + 26;
        H.spr(H.u, s.icon, 0, sx, sy + 1);
        U.text(s.name + '　MP' + PA.mpCost(s), sx + 18, sy + 6, 5.5, '#f0e0c0', 'left', { max: (w - 34) / 3 - 20 });
        U.text(s.desc, sx + 18, sy + 14, 4.5, '#a8a0b0', 'left', { max: (w - 34) / 3 - 20 });
      });
    });
  };
  TABV.quest = function (o, x0, y0, w, h) {
    const P = H.P;
    U.text('受けている依頼', x0, y0 + 6, 7.5, '#ffe0a0', 'left', { bold: true });
    let y = y0 + 18;
    if (!P.quests.length) U.text('なし（街の掲示板で受けられる）', x0, y + 4, 6.5, '#908898');
    for (const q of P.quests) { const hv = questHave(q); U.text(questName(q) + '　' + Math.min(hv, q.n) + '/' + q.n + (hv >= q.n ? '　達成！掲示板へ' : ''), x0, y + 4, 6.5, hv >= q.n ? '#a0ff90' : '#e0d8c8'); y += 12; }
    U.text('旅の記録', x0, y0 + 70, 7.5, '#ffe0a0', 'left', { bold: true });
    const R = H.D.regions;
    R.order.forEach((k, i) => {
      const r = R.list[k], lit = P.lit[k], D = H.D.dungeons.list[r.dungeon];
      const yy = y0 + 82 + i * 16;
      U.text((lit ? '☀ ' : '・ ') + r.name, x0, yy, 6.5, lit ? '#fff0b0' : P.seen[k] ? '#d0c8c0' : '#605868');
      U.text(P.seen[k] ? r.lighthouse + (lit ? '　点火' : '　残光') : '未踏', x0 + 90, yy, 6, lit ? '#ffe080' : '#908898');
      U.text(P.seen[k] ? D.name + (P.bossKilled[D.boss] ? '　踏破' : P.lamps[r.dungeon] ? '　' + Math.max(...P.lamps[r.dungeon]) + '階の灯' : '') : '', x0 + 180, yy, 6, '#c0b0d0');
    });
  };
  TABV.beast = function (o, x0, y0, w, h) {
    const P = H.P, MD = H.D.monsters;
    const ids = Object.keys(MD.list).concat(Object.keys(MD.bosses));
    const n = ids.filter(k => P.bestiary[k]).length;
    U.text('魔獣図鑑　' + n + '/' + ids.length, x0, y0 + 6, 7.5, '#ffe0a0', 'left', { bold: true });
    const cols = 2, cw = (w - 4) / cols;
    U.list('beast', x0, y0 + 14, w, h - 16, Math.ceil(ids.length / cols), 22, (r, x, y, ww, hh) => {
      for (let c = 0; c < cols; c++) {
        const k = ids[r * cols + c]; if (!k) continue;
        const d = MD.list[k] || MD.bosses[k], got = P.bestiary[k];
        const bx = x + c * cw;
        H.u.fillStyle = 'rgba(0,0,0,0.25)'; H.u.fillRect(bx, y + 1, cw - 4, hh - 2);
        const spr = MD.list[k] ? 'm_' + k : d.spr; const inf = H.sprInfo(spr);
        if (inf) { const sc = Math.min(1, 20 / Math.max(inf[2], inf[3])); H.u.save(); if (!got) H.u.filter = 'brightness(0)'; H.spr(H.u, spr, 0, bx + 12 - inf[2] * sc / 2, y + 11 - inf[3] * sc / 2, false, got ? 1 : 0.5, sc); H.u.restore(); }
        U.text(got ? d.name : '？？？', bx + 26, y + 8, 6.5, got ? (MD.bosses[k] ? '#ffb090' : '#f0e8d8') : '#605868');
        if (got) U.text('討伐 ' + got + (d.weak ? '　弱点:' + H.D.magic.elements[d.weak].name.split('・')[0] : ''), bx + 26, y + 16, 5.5, '#a8a0b0');
      }
    });
  };
  TABV.settings = function (o, x0, y0, w, h) {
    settingsBody(o, x0, y0);
    if (U.button(x0, y0 + 120, 110, 16, '記録してタイトルへ', { size: 6.5 })) {
      confirmBox(o, '記録してタイトル画面に戻りますか？', () => { if (!H.S.boss || H.S.boss.tier === 'wander') PL().saveGame('auto'); M.closeAll(); H.toTitle(); });
    }
    U.text('※ 記録は街の宿・教会、灯台、灯の間で。移動や点火でも自動で記録される', x0, y0 + 146, 5.5, '#a098a8', 'left', { max: w });
  };
  function settingsBody(o, x0, y0) {
    const s = H.settings;
    U.text('設定', x0, y0 + 6, 7.5, '#ffe0a0', 'left', { bold: true });
    const row = (y, label, val, dec, inc) => {
      U.text(label, x0, y + 7, 7, '#e0d8c8');
      if (U.button(x0 + 70, y, 16, 14, '−')) dec();
      U.text(val, x0 + 110, y + 7, 7, '#fff', 'center', { bold: true });
      if (U.button(x0 + 134, y, 16, 14, '+')) inc();
    };
    row(y0 + 16, '音楽', Math.round(s.bgm * 10), () => { s.bgm = Math.max(0, s.bgm - 0.1); H.applySettings(); }, () => { s.bgm = Math.min(1, s.bgm + 0.1); H.applySettings(); });
    row(y0 + 34, '効果音', Math.round(s.sfx * 10), () => { s.sfx = Math.max(0, s.sfx - 0.1); H.applySettings(); }, () => { s.sfx = Math.min(1, s.sfx + 0.1); H.applySettings(); });
    U.text('振動', x0, y0 + 59, 7, '#e0d8c8');
    if (U.button(x0 + 70, y0 + 52, 80, 14, s.vibrate ? 'オン' : 'オフ', { sel: s.vibrate })) { s.vibrate = !s.vibrate; H.applySettings(); H.vibrate(40); }
    U.text('ボタンの濃さ', x0, y0 + 77, 7, '#e0d8c8');
    if (U.button(x0 + 70, y0 + 70, 80, 14, ['薄い', '普通', '濃い'][s.btn], {})) { s.btn = (s.btn + 1) % 3; H.applySettings(); }
    U.text('操作：左側をドラッグで移動。右側のボタンで攻撃・回避・魔法。', x0, y0 + 96, 5.5, '#a8a0b0');
    U.text('キーボード：WASD移動 J攻撃 K強攻撃(長押しで溜め) Space回避 F防御 1-3魔法 Q切替 4-7道具', x0, y0 + 105, 5.5, '#a8a0b0');
  }
  DEFS.settings = {
    draw(o) {
      const r = midPanel(240, 130, null);
      settingsBody(o, r.x + 14, r.y + 4);
      if (U.button(r.x + 80, r.y + r.h - 20, 80, 15, '閉じる', { sfx: 'cancel' })) M.close();
    },
  };

  // ===================================================================== 地図
  DEFS.map = {
    draw(o) {
      const S = H.S, m = S.map, P = H.P, T = H.T;
      if (bigPanel(o, m.name)) return;
      const mc = U.miniCanvas(m);
      const aw = BIG.w - 120, ah = BIG.h - 30;
      const sc = Math.min(aw / m.w, ah / m.h);
      const x = BIG.x + 8 + (aw - m.w * sc) / 2, y = BIG.y + 22 + (ah - m.h * sc) / 2;
      const u = H.u;
      u.fillStyle = '#000'; u.fillRect(x - 1, y - 1, m.w * sc + 2, m.h * sc + 2);
      u.imageSmoothingEnabled = false;
      u.drawImage(mc, x, y, m.w * sc, m.h * sc);
      if (m.fog) u.drawImage(m.fog, x, y, m.w * sc, m.h * sc);
      for (const [mx, my, col, r] of U.markers(m)) {
        if (m.seen && !m.seen[Math.floor(my / T) * m.w + Math.floor(mx / T)]) continue;
        u.fillStyle = col; u.fillRect(x + mx / T * sc - r, y + my / T * sc - r, r * 2, r * 2);
      }
      const blink = Math.floor(performance.now() / 300) % 2;
      u.fillStyle = blink ? '#fff' : '#ff6060';
      u.beginPath(); u.arc(x + S.pl.x / T * sc, y + S.pl.y / T * sc, 2.5, 0, Math.PI * 2); u.fill();
      if (P.dropBag && P.dropBag.loc === PL().locKey(S.loc)) { u.fillStyle = '#ffd040'; u.fillRect(x + P.dropBag.x / T * sc - 2, y + P.dropBag.y / T * sc - 2, 4, 4); }
      // 凡例と大陸
      const lx = BIG.x + BIG.w - 106;
      const leg = [['#ffffff', 'あなた'], ['#ffe080', '街'], ['#fff8c0', '灯台'], ['#c080ff', 'ダンジョン'], ['#80ffff', '下り階段'], ['#80e0ff', 'ワープ・泉'], ['#ff6060', '大扉'], ['#ffd040', '落とし袋']];
      leg.forEach(([c, n], i) => { u.fillStyle = c; u.fillRect(lx, BIG.y + 24 + i * 9, 4, 4); U.text(n, lx + 7, BIG.y + 26 + i * 9, 5.5, '#d0c8c0'); });
      U.text('灯環大陸ルミナ', lx, BIG.y + 106, 6.5, '#ffe0a0', 'left', { bold: true });
      H.D.regions.order.forEach((k, i) => {
        const r = H.D.regions.list[k];
        U.text((P.lit[k] ? '☀' : '・') + r.name, lx, BIG.y + 117 + i * 10, 6, P.lit[k] ? '#fff0b0' : P.seen[k] ? '#c0b8c0' : '#585060', 'left', { max: 100 });
      });
      if (m.kind === 'dungeon') U.text(m.floor + '階　灯の間は' + H.D.dungeons.rules.lampEvery + '階ごと', lx, BIG.y + BIG.h - 10, 5.5, '#a0e0ff');
    },
  };

  // ===================================================================== エンディング
  const ENDING = [
    ['灰之王ナルハ・グラーゼは、', '深層の底で再び眠りについた。'],
    ['六基の灯台が光の輪を結び、', '灰の潮は大陸の縁へと退いていく。'],
    ['灰のエルダが遺した杖は、', 'いまもラントゥの教会に飾られている。'],
    ['残光だけだった灯台に、', '本来の光が戻った。'],
    ['灯守の旅は、ここでひとまず終わる。'],
    ['けれど灯環の底には、', 'まだ灰之王の核が眠っている――'],
    ['灰都の灯守２', '― 完 ―'],
    ['企画・仕様：灰都の灯守 仕様書', '制作：Claude Code', 'グラフィック・音楽：すべて手続き生成'],
    ['遊んでくれてありがとう。'],
  ];
  DEFS.ending = {
    noBack: true, quiet: true,
    init(o) { H.audio.music('ending'); },
    draw(o) {
      const u = H.u, E = U.edges();
      const a = Math.min(1, o.t / 2);
      u.fillStyle = 'rgba(8,6,4,' + a * 0.85 + ')'; u.fillRect(E.L, E.T, E.W, E.H);
      const per = 5;
      const i = Math.min(ENDING.length - 1, Math.floor(o.t / per));
      const k = (o.t % per) / per;
      const al = i === ENDING.length - 1 ? Math.min(1, k * 3) : Math.min(1, k * 4, (1 - k) * 4);
      u.globalAlpha = al;
      const lines = ENDING[i];
      lines.forEach((l, j) => U.text(l, H.W / 2, H.H / 2 - (lines.length - 1) * 9 + j * 18, i === 6 && j === 0 ? 16 : 9, '#f4e8cc', 'center', { serif: true, bold: i === 6 }));
      u.globalAlpha = 1;
      // 光の粒
      for (let n = 0; n < 30; n++) { const t = (o.t * 0.05 + n * 0.137) % 1; u.fillStyle = 'rgba(255,230,160,' + (0.5 * Math.sin(t * Math.PI)) + ')'; u.fillRect(((n * 97) % 384), H.H - t * H.H, 1.5, 1.5); }
      if (o.t > per * (ENDING.length - 1) + 2) {
        if (U.button(H.W / 2 - 60, H.H - 30, 120, 16, '旅を続ける', { sfx: 'ok' })) { M.close(); PL().travel({ kind: 'field', id: 'ash' }, 'lighthouse'); PL().toast('灰都に灯がともった。冒険はまだ続けられる', '#fff0a0'); }
      } else if (U.taps.length) { U.taps = []; o.t = Math.min(o.t + per - (o.t % per), per * (ENDING.length - 1)); }
    },
  };
})();

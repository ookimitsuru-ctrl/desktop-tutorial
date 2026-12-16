import {
  distance, bearing, destination, relAngle, proximityGain, directMix, zone,
  formatDistance, compassName, relativeName, HEAR_RADIUS, FULL_RADIUS, HERE_RADIUS,
} from './geo.js';
import { Sensors } from './sensors.js';
import { SpatialAudio } from './audio.js';
import { ARView } from './ar.js';
import { allPins, savePin, deletePin, isPersistent } from './store.js';
import { demoCover } from './demo.js';

const $ = (id) => document.getElementById(id);
const FALLBACK = { lat: 35.681236, lng: 139.767125, accuracy: 9999 }; // GPS が無い時の仮位置（東京駅）
const LOAD_RADIUS = 600, UNLOAD_RADIUS = 700, MAX_VOICES = 6;

const sensors = new Sensors();
const audio = new SpatialAudio();
const ar = new ARView($('cam'), $('arLayer'), (id) => openDetail(id));

const state = {
  pins: [],
  covers: new Map(), // pinId -> objectURL
  computed: [],      // 毎フレームの計算結果
  detailId: null,
  arOpen: false,
  sim: { on: false, pinId: null, dist: 300, dir: 0 },
  manual: { on: false, heading: 0 },
};

// ---------- 現在地・向き ----------

function myPosition() {
  if (state.sim.on) {
    const pin = state.pins.find((p) => p.id === state.sim.pinId);
    if (pin) return { ...destination(pin, state.sim.dir + 180, state.sim.dist), accuracy: 0, sim: true };
  }
  return sensors.position;
}

function myHeading() {
  if (state.manual.on) return state.manual.heading;
  return sensors.heading;
}

// ---------- 毎フレームの更新 ----------

let lastList = 0;
function frame(now) {
  const me = myPosition();
  const heading = myHeading();
  state.computed = me
    ? state.pins.map((pin) => {
        const d = distance(me, pin);
        const brg = bearing(me, pin);
        return { pin, d, brg, rel: heading == null ? null : relAngle(brg, heading), gain: proximityGain(d), cover: state.covers.get(pin.id) };
      }).sort((a, b) => a.d - b.d)
    : [];

  syncAudio(heading);
  drawRadar(me, heading);
  if (state.arOpen) {
    ar.render(state.computed, heading, sensors.elevation);
    updateArInfo(heading);
  }
  if (now - lastList > 250) {
    lastList = now;
    renderList();
    renderNearest(me);
    renderStats(me, heading);
  }
  requestAnimationFrame(frame);
}

function syncAudio(heading) {
  if (!audio.ctx) return;
  state.computed.forEach((c, i) => {
    const id = c.pin.id;
    const nearest = i < MAX_VOICES; // computed は近い順
    if (nearest && c.d < LOAD_RADIUS && !audio.has(id)) {
      audio.load(c.pin).then(() => audio.failed(id) && toast(`「${c.pin.title}」の音源を再生できません`));
    }
    if (!audio.has(id)) return;
    if (!nearest || c.d > UNLOAD_RADIUS) return audio.unload(id);
    // 「その場」では方向が意味をなさないので普通のステレオで聴かせる
    const rel = c.d <= HERE_RADIUS || heading == null ? null : c.rel;
    audio.update(id, c.gain, rel, directMix(c.d));
  });
}

// ---------- レーダー ----------

const radar = $('radar');
const rctx = radar.getContext('2d');
const RANGE = 650;
const scaleR = (d, R) => R * Math.sqrt(Math.min(d, RANGE) / RANGE); // 50m も 500m も見えるように平方根スケール

function drawRadar(me, heading) {
  const dpr = window.devicePixelRatio || 1;
  const w = radar.clientWidth, h = radar.clientHeight;
  if (radar.width !== Math.round(w * dpr) || radar.height !== Math.round(h * dpr)) {
    radar.width = Math.round(w * dpr);
    radar.height = Math.round(h * dpr);
  }
  const g = rctx;
  g.setTransform(dpr, 0, 0, dpr, 0, 0);
  g.clearRect(0, 0, w, h);
  const cx = w / 2, cy = h / 2, R = Math.min(w, h) / 2 - 18;
  const css = getComputedStyle(document.documentElement);
  const accent = css.getPropertyValue('--accent').trim();
  const ink = css.getPropertyValue('--ink').trim();
  const dim = css.getPropertyValue('--dim').trim();
  const up = heading ?? 0; // 向いている方向を上に

  // 聞こえる範囲（500m）を塗る
  g.fillStyle = 'rgba(255,90,54,0.08)';
  g.beginPath(); g.arc(cx, cy, scaleR(HEAR_RADIUS, R), 0, Math.PI * 2); g.fill();
  g.fillStyle = 'rgba(255,90,54,0.16)';
  g.beginPath(); g.arc(cx, cy, scaleR(FULL_RADIUS, R), 0, Math.PI * 2); g.fill();
  g.lineWidth = 1;
  for (const [d, label, col] of [[FULL_RADIUS, '50m', accent], [200, '200m', dim], [HEAR_RADIUS, '500m', accent]]) {
    const r = scaleR(d, R);
    g.strokeStyle = col; g.globalAlpha = col === dim ? 0.5 : 0.9;
    g.beginPath(); g.arc(cx, cy, r, 0, Math.PI * 2); g.stroke();
    g.globalAlpha = 1;
    g.fillStyle = col; g.font = '12px "Zen Kaku Gothic New", sans-serif';
    g.fillText(label, cx + 4, cy - r + 14);
  }

  // 北の印
  const na = ((0 - up) * Math.PI) / 180;
  g.fillStyle = ink; g.font = '700 13px "Zen Kaku Gothic New", sans-serif';
  g.textAlign = 'center'; g.textBaseline = 'middle';
  g.fillText('N', cx + Math.sin(na) * (R + 9), cy - Math.cos(na) * (R + 9));

  // 自分（向いている方向の扇）
  if (heading != null) {
    const grd = g.createRadialGradient(cx, cy, 0, cx, cy, R * 0.6);
    grd.addColorStop(0, 'rgba(244,239,232,0.28)');
    grd.addColorStop(1, 'rgba(244,239,232,0)');
    g.fillStyle = grd;
    g.beginPath(); g.moveTo(cx, cy); g.arc(cx, cy, R * 0.6, -Math.PI / 2 - 0.45, -Math.PI / 2 + 0.45); g.closePath(); g.fill();
  }
  g.fillStyle = ink;
  g.beginPath(); g.arc(cx, cy, 6, 0, Math.PI * 2); g.fill();

  // ピン
  for (const c of state.computed) {
    const a = ((c.brg - up) * Math.PI) / 180;
    const r = scaleR(c.d, R);
    const x = cx + Math.sin(a) * r, y = cy - Math.cos(a) * r;
    const z = zone(c.d);
    g.fillStyle = z === 'far' ? dim : accent;
    g.beginPath(); g.arc(x, y, z === 'full' ? 9 : 7, 0, Math.PI * 2); g.fill();
    if (c.gain > 0) {
      g.strokeStyle = accent; g.globalAlpha = 0.5;
      g.beginPath(); g.arc(x, y, 10 + c.gain * 10 + ((performance.now() / 60) % 10), 0, Math.PI * 2); g.stroke();
      g.globalAlpha = 1;
    }
    g.fillStyle = ink; g.font = '12px "Zen Kaku Gothic New", sans-serif';
    g.textAlign = 'center';
    g.fillText(c.pin.title.slice(0, 12), Math.max(40, Math.min(w - 40, x)), y + 21);
  }
  g.textAlign = 'start'; g.textBaseline = 'alphabetic';
}

// ---------- 表示 ----------

function renderStats(me, heading) {
  const gps = $('gpsStat');
  if (state.sim.on && me?.sim) gps.textContent = 'シミュレート中';
  else if (sensors.position) gps.textContent = `GPS ±${Math.round(sensors.position.accuracy)}m`;
  else gps.textContent = sensors.geoError || 'GPS 取得中…';
  gps.classList.toggle('bad', !me || (!me.sim && me.accuracy > 30));

  const hs = $('headStat');
  if (heading == null) hs.textContent = '方位センサーなし';
  else hs.textContent = `${compassName(heading)} ${Math.round(heading)}°${state.manual.on ? '（手動）' : ''}`;
  hs.classList.toggle('bad', heading == null);
}

function renderNearest(me) {
  const el = $('nearest');
  if (!me) { el.innerHTML = `<p class="muted">${esc(sensors.geoError || '現在地を取得しています…')}</p>`; return; }
  const c = state.computed[0];
  if (!c) { el.innerHTML = '<p class="muted">周りに貼られた音楽はまだありません</p>'; return; }
  const z = zone(c.d);
  const dir = c.d <= HERE_RADIUS ? 'この場所' : c.rel == null ? `${compassName(c.brg)}の方角` : relativeName(c.rel);
  const status = z === 'full' ? '音量100% · ARで見えます' : z === 'hear' ? `音量${Math.round(c.gain * 100)}% · ${dir}から聞こえます` : `あと${formatDistance(c.d - HEAR_RADIUS)}で聞こえ始めます`;
  el.innerHTML = `<b>${esc(c.pin.title)}</b><span class="big-d">${formatDistance(c.d)}</span><span class="st ${z}">${esc(status)}</span>`;
}

let listKey = '';
function renderList() {
  const ul = $('pinList');
  $('emptyList').hidden = state.pins.length > 0;
  const rows = state.computed.length ? state.computed : state.pins.map((pin) => ({ pin, d: null, gain: 0, rel: null, cover: state.covers.get(pin.id) }));
  const key = rows.map((r) => r.pin.id).join();
  if (key !== listKey) {
    listKey = key;
    ul.innerHTML = rows.map((r) => `
      <li><button type="button" class="pin" data-id="${esc(r.pin.id)}">
        <img src="${esc(r.cover || '')}" alt="">
        <span class="pin-t"><b>${esc(r.pin.title)}</b><span>${esc(r.pin.artist || '')}</span></span>
        <span class="pin-m"><span class="pin-d"></span><span class="meter"><i></i></span></span>
        <span class="arrow" aria-hidden="true">↑</span>
      </button></li>`).join('');
  }
  rows.forEach((r, i) => {
    const li = ul.children[i];
    if (!li) return;
    li.querySelector('.pin-d').textContent = r.d == null ? '—' : formatDistance(r.d);
    li.querySelector('.meter i').style.width = `${Math.round(r.gain * 100)}%`;
    const arrow = li.querySelector('.arrow');
    arrow.style.visibility = r.rel == null || r.d <= HERE_RADIUS ? 'hidden' : 'visible';
    arrow.style.transform = `rotate(${r.rel || 0}deg)`;
    li.firstElementChild.dataset.zone = r.d == null ? 'far' : zone(r.d);
  });
}

function updateArInfo(heading) {
  const c = state.computed[0];
  $('arInfo').textContent = c ? `${c.pin.title} · ${formatDistance(c.d)}` : '近くにピンはありません';
  let hint = '';
  if (heading == null) hint = '方位センサーが使えないため、方向は合いません';
  else if (!c || c.d >= HEAR_RADIUS) hint = '500m 以内に近づくと、方向の目印が出ます';
  else if (c.d > FULL_RADIUS) hint = `あと${formatDistance(c.d - FULL_RADIUS)}でジャケットが見えます`;
  else hint = 'ジャケットをタップすると歌詞とスタッフ情報';
  $('arHint').textContent = hint;
}

// ---------- 詳細 ----------

function openDetail(id) {
  const pin = state.pins.find((p) => p.id === id);
  if (!pin) return;
  state.detailId = id;
  const c = state.computed.find((x) => x.pin.id === id);
  const credits = (pin.credits || '').split('\n').map((l) => l.trim()).filter(Boolean).map((l) => {
    const m = l.match(/^(.+?)\s*[:：]\s*(.*)$/);
    return m ? `<dt>${esc(m[1])}</dt><dd>${esc(m[2]) || '—'}</dd>` : `<dt></dt><dd>${esc(l)}</dd>`;
  }).join('');
  const when = new Date(pin.createdAt).toLocaleString('ja-JP');
  $('detailBody').innerHTML = `
    <img class="cover" src="${esc(state.covers.get(id) || '')}" alt="ジャケット">
    <h2>${esc(pin.title)}</h2>
    <p class="artist">${esc(pin.artist || '')}</p>
    <p class="muted small">${c ? `${formatDistance(c.d)} · 音量${Math.round(c.gain * 100)}% · ` : ''}${pin.audioBlob ? esc(pin.audioName || '音源ファイル') : 'デモ曲'}</p>
    <h3>歌詞</h3>
    ${pin.lyrics ? `<p class="lyrics">${esc(pin.lyrics)}</p>` : '<p class="muted">未登録</p>'}
    <h3>スタッフ</h3>
    ${credits ? `<dl class="credits">${credits}</dl>` : '<p class="muted">未登録</p>'}
    <p class="muted small">${esc(when)} に貼りました · ${pin.lat.toFixed(6)}, ${pin.lng.toFixed(6)}${pin.accuracy < 9999 ? `（±${Math.round(pin.accuracy)}m）` : '（仮の位置）'}</p>`;
  $('detailSheet').showModal();
}

$('detailClose').onclick = () => $('detailSheet').close();
$('detailDelete').onclick = async () => {
  const pin = state.pins.find((p) => p.id === state.detailId);
  if (!pin || !confirm(`「${pin.title}」を削除しますか？`)) return;
  await deletePin(pin.id);
  audio.unload(pin.id);
  URL.revokeObjectURL(state.covers.get(pin.id));
  state.covers.delete(pin.id);
  state.pins = state.pins.filter((p) => p.id !== pin.id);
  if (state.sim.pinId === pin.id) state.sim.pinId = state.pins.at(-1)?.id ?? null;
  renderSimPins();
  $('detailSheet').close();
  toast('削除しました');
};
$('detailSim').onclick = () => {
  state.sim.pinId = state.detailId;
  $('simOn').checked = state.sim.on = true;
  renderSimPins();
  $('simPanel').open = true;
  $('detailSheet').close();
  $('simPanel').scrollIntoView({ behavior: 'smooth' });
};
$('pinList').addEventListener('click', (e) => {
  const b = e.target.closest('.pin');
  if (b) openDetail(b.dataset.id);
});

// ---------- ピンを貼る ----------

$('pinBtn').onclick = () => {
  const p = sensors.position;
  $('pinWhere').textContent = p
    ? `現在地 ${p.lat.toFixed(6)}, ${p.lng.toFixed(6)}（誤差 ±${Math.round(p.accuracy)}m）${p.accuracy > 30 ? ' — 誤差が大きめです。屋外で少し待つと精度が上がります' : ''}`
    : `GPS がまだ取れていないため、仮の位置（東京駅）に貼ります。シミュレーターで試せます。`;
  $('pinForm').reset();
  $('pinSheet').showModal();
};
$('pinCancel').onclick = () => $('pinSheet').close();

$('pinForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  const f = new FormData(e.target);
  const btn = $('pinSave');
  btn.disabled = true;
  try {
    const p = sensors.position || FALLBACK;
    const seed = Math.floor(Math.random() * 1e6);
    const title = String(f.get('title')).trim() || '無題';
    const artist = String(f.get('artist') || '').trim();
    const audioFile = f.get('audio');
    const coverFile = f.get('cover');
    const pin = {
      id: `${Date.now().toString(36)}-${seed.toString(36)}`,
      title, artist,
      lyrics: String(f.get('lyrics') || '').trim(),
      credits: String(f.get('credits') || '').trim(),
      lat: p.lat, lng: p.lng, accuracy: p.accuracy,
      createdAt: Date.now(),
      seed,
      audioBlob: audioFile && audioFile.size ? audioFile : null,
      audioName: audioFile && audioFile.size ? audioFile.name : null,
      coverBlob: coverFile && coverFile.size ? coverFile : await demoCover(title, artist, seed),
    };
    await savePin(pin);
    addPin(pin);
    state.sim.pinId = pin.id;
    renderSimPins();
    $('pinSheet').close();
    toast(isPersistent() ? `「${title}」をここに貼りました` : `「${title}」を貼りました（保存できない環境のため、閉じると消えます）`);
  } catch (err) {
    console.error(err);
    toast('保存できませんでした');
  } finally {
    btn.disabled = false;
  }
});

function addPin(pin) {
  state.pins.push(pin);
  if (pin.coverBlob) state.covers.set(pin.id, URL.createObjectURL(pin.coverBlob));
}

// ---------- AR ----------

$('arBtn').onclick = async () => {
  $('arView').hidden = false;
  state.arOpen = true;
  try {
    await ar.start();
  } catch (err) {
    console.warn(err);
    $('arHint').textContent = 'カメラを使えません（許可を確認してください）。目印だけ表示します';
  }
};
$('arClose').onclick = () => {
  state.arOpen = false;
  ar.stop();
  $('arView').hidden = true;
};

// ---------- シミュレーター ----------

function renderSimPins() {
  const sel = $('simPin');
  sel.innerHTML = state.pins.map((p) => `<option value="${esc(p.id)}">${esc(p.title)}</option>`).join('');
  if (state.sim.pinId) sel.value = state.sim.pinId;
  else state.sim.pinId = sel.value || null;
}
function syncSimLabels() {
  $('simDistOut').textContent = `${state.sim.dist}m`;
  $('simDirOut').textContent = `${compassName(state.sim.dir)} ${state.sim.dir}°`;
  $('manHeadOut').textContent = `${compassName(state.manual.heading)} ${state.manual.heading}°`;
}
$('simOn').onchange = (e) => {
  state.sim.on = e.target.checked;
  if (state.sim.on && !state.pins.length) toast('先にピンを貼ってください');
};
$('simPin').onchange = (e) => { state.sim.pinId = e.target.value; };
$('simDist').oninput = (e) => { state.sim.dist = Number(e.target.value); syncSimLabels(); };
$('simDir').oninput = (e) => { state.sim.dir = Number(e.target.value); syncSimLabels(); };
$('manHeadOn').onchange = (e) => { state.manual.on = e.target.checked; };
$('manHead').oninput = (e) => { state.manual.heading = Number(e.target.value); syncSimLabels(); };
$('simQuick').addEventListener('click', (e) => {
  const d = e.target.dataset.d;
  if (d == null) return;
  state.sim.dist = Number(d);
  $('simDist').value = d;
  if (!state.sim.on) { $('simOn').checked = state.sim.on = true; }
  syncSimLabels();
});

// ---------- 起動 ----------

$('startBtn').onclick = async () => {
  // iPhone の制限：音とセンサーの許可はタップの処理の中で同期的に始める
  const unlock = audio.unlock();
  const perm = sensors.requestOrientationPermission();
  sensors.startGeo();
  const [, p] = await Promise.allSettled([unlock, perm]);
  sensors.startOrientation();
  if (p.value === 'denied') toast('方位センサーが許可されませんでした（方向はわかりません）');
  keepAwake();
  $('start').hidden = true;
};

let wakeLock = null;
async function keepAwake() {
  try { wakeLock = await navigator.wakeLock?.request('screen'); } catch {}
}
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState === 'visible') {
    if ($('start').hidden) keepAwake();
    audio.ctx?.resume();
  }
});

function toast(msg) {
  const t = $('toast');
  t.textContent = msg;
  t.classList.add('show');
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => t.classList.remove('show'), 2800);
}

function esc(s) {
  return String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

if (!window.isSecureContext) {
  $('startWarn').textContent = 'このページは https で開く必要があります（位置情報・カメラが使えません）';
}

(async () => {
  for (const pin of await allPins()) addPin(pin);
  state.sim.pinId = state.pins.at(-1)?.id ?? null;
  renderSimPins();
  syncSimLabels();
  requestAnimationFrame(frame);
})();

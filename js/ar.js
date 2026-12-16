// カメラ映像の上に、ピンの方向と距離に合わせてジャケットを浮かべる（位置ベースAR）
import { relAngle, formatDistance, FULL_RADIUS, HERE_RADIUS } from './geo.js';

const H_FOV = 50; // 縦持ちでの画面横方向の視野角（度）。機種で多少違う

export class ARView {
  constructor(video, layer, onTap) {
    this.video = video;
    this.layer = layer;
    this.onTap = onTap;
    this.stream = null;
    this.nodes = new Map();
  }

  async start() {
    if (this.stream) return;
    if (!navigator.mediaDevices?.getUserMedia) throw new Error('このブラウザはカメラに対応していません');
    this.stream = await navigator.mediaDevices.getUserMedia({
      video: { facingMode: { ideal: 'environment' }, width: { ideal: 1280 }, height: { ideal: 720 } },
      audio: false,
    });
    this.video.srcObject = this.stream;
    await this.video.play().catch(() => {});
  }

  stop() {
    this.stream?.getTracks().forEach((t) => t.stop());
    this.stream = null;
    this.video.srcObject = null;
  }

  // items: [{pin, d, brg, cover}]
  render(items, heading, elevation) {
    const W = this.layer.clientWidth, H = this.layer.clientHeight;
    const pxPerDeg = W / H_FOV;
    const horizon = H / 2 + (elevation == null ? -H * 0.05 : Math.max(-60, Math.min(60, elevation)) * pxPerDeg);
    const seen = new Set();
    for (const it of items) {
      if (it.d >= 500) continue;
      seen.add(it.pin.id);
      const near = it.d <= FULL_RADIUS;
      let el = this.nodes.get(it.pin.id);
      if (!el || el.dataset.near !== String(near)) {
        el?.remove();
        el = this.#make(it, near);
        this.nodes.set(it.pin.id, el);
        this.layer.append(el);
      }
      const here = it.d <= HERE_RADIUS || heading == null;
      const rel = here ? 0 : relAngle(it.brg, heading);
      el.querySelector('.ar-dist').textContent = here && it.d <= HERE_RADIUS ? 'ここ' : formatDistance(it.d);
      const half = H_FOV / 2;
      if (Math.abs(rel) > half + 8) {
        // 画面外：端に矢印を出す
        el.classList.add('edge');
        const left = rel < 0;
        el.style.transform = `translate3d(${left ? 8 : W - 8}px, ${horizon}px, 0) translate(${left ? '0' : '-100%'}, -50%)`;
        el.querySelector('.ar-arrow').textContent = left ? '◀' : '▶';
        continue;
      }
      el.classList.remove('edge');
      const x = W / 2 + rel * pxPerDeg;
      const scale = near ? Math.max(0.6, Math.min(1.15, 1.25 - it.d / 80)) : Math.max(0.7, 1.1 - it.d / 600);
      el.style.transform = `translate3d(${x}px, ${horizon}px, 0) translate(-50%, -50%) scale(${scale})`;
      el.style.zIndex = String(1000 - Math.round(it.d));
    }
    for (const [id, el] of this.nodes) {
      if (!seen.has(id)) { el.remove(); this.nodes.delete(id); }
    }
  }

  #make(it, near) {
    const el = document.createElement('button');
    el.type = 'button';
    el.className = near ? 'ar-card' : 'ar-marker';
    el.dataset.near = String(near);
    if (near) {
      const img = document.createElement('img');
      img.src = it.cover;
      img.alt = '';
      const cap = document.createElement('span');
      cap.className = 'ar-cap';
      const t = document.createElement('b');
      t.textContent = it.pin.title;
      const a = document.createElement('span');
      a.textContent = it.pin.artist || '';
      cap.append(t, a);
      el.append(img, cap);
    } else {
      const t = document.createElement('b');
      t.textContent = `♪ ${it.pin.title}`;
      el.append(t);
    }
    const d = document.createElement('span');
    d.className = 'ar-dist';
    const arrow = document.createElement('span');
    arrow.className = 'ar-arrow';
    el.append(d, arrow);
    el.addEventListener('click', () => this.onTap(it.pin.id));
    return el;
  }
}

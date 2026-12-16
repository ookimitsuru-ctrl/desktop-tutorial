// 空間オーディオ：ピンごとに「ループ再生 → 音量 → HRTF で方向づけ」の経路を作る
import { demoBuffer } from './demo.js';
import { toRad } from './geo.js';

export class SpatialAudio {
  ctx = null;
  master = null;
  voices = new Map(); // pinId -> voice | 'loading' | 'error'

  // ボタンを押した処理の中で呼ぶこと（iPhone の自動再生制限のため）
  unlock() {
    if (!this.ctx) {
      // iPhone のマナーモードでも鳴らす（iOS 16.4+）
      if (navigator.audioSession) try { navigator.audioSession.type = 'playback'; } catch {}
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return Promise.reject(new Error('Web Audio 非対応'));
      this.ctx = new AC();
      this.master = this.ctx.createGain();
      this.master.connect(this.ctx.destination);
      // 無音を一瞬鳴らしてロックを外す
      const s = this.ctx.createBufferSource();
      s.buffer = this.ctx.createBuffer(1, 1, this.ctx.sampleRate);
      s.connect(this.ctx.destination);
      s.start(0);
    }
    return this.ctx.resume();
  }

  get running() { return this.ctx && this.ctx.state === 'running'; }

  has(id) { return this.voices.has(id); }
  failed(id) { return this.voices.get(id) === 'error'; }

  async load(pin) {
    if (!this.ctx || this.voices.has(pin.id)) return;
    this.voices.set(pin.id, 'loading');
    try {
      const buffer = pin.audioBlob
        ? await decode(this.ctx, await pin.audioBlob.arrayBuffer())
        : demoBuffer(this.ctx, pin.seed || 0);
      if (this.voices.get(pin.id) !== 'loading') return; // 読み込み中に削除された
      const ctx = this.ctx;
      const src = ctx.createBufferSource();
      src.buffer = buffer;
      src.loop = true;
      const spatial = ctx.createGain();
      const direct = ctx.createGain();
      spatial.gain.value = 0;
      direct.gain.value = 0;
      const panner = ctx.createPanner();
      panner.panningModel = 'HRTF';
      panner.distanceModel = 'linear';
      panner.rolloffFactor = 0; // 距離による減衰は自前で計算する
      panner.channelCount = 1;
      panner.channelCountMode = 'explicit';
      src.connect(spatial).connect(panner).connect(this.master);
      src.connect(direct).connect(this.master);
      src.start(0, Math.random() * buffer.duration * 0.5);
      this.voices.set(pin.id, { src, spatial, direct, panner });
    } catch (err) {
      console.warn('音源を読み込めませんでした', pin.title, err);
      this.voices.set(pin.id, 'error');
    }
  }

  // gain: 0〜1 / rel: 正面からの角度（右が+、null なら方向なし）/ mix: 0=空間 1=ステレオ
  update(id, gain, rel, mix) {
    const v = this.voices.get(id);
    if (!v || typeof v === 'string') return;
    const t = this.ctx.currentTime;
    const a = rel == null ? 0 : toRad(rel);
    const m = rel == null ? 1 : mix;
    v.spatial.gain.setTargetAtTime(gain * (1 - m), t, 0.15);
    v.direct.gain.setTargetAtTime(gain * m, t, 0.15);
    // 聞く人は原点で -Z 方向を向いている。右 = +X
    const x = Math.sin(a), z = -Math.cos(a);
    const p = v.panner;
    if (p.positionX) {
      p.positionX.setTargetAtTime(x, t, 0.05);
      p.positionY.setTargetAtTime(0, t, 0.05);
      p.positionZ.setTargetAtTime(z, t, 0.05);
    } else {
      p.setPosition(x, 0, z);
    }
  }

  unload(id) {
    const v = this.voices.get(id);
    this.voices.delete(id);
    if (!v || typeof v === 'string') return;
    try { v.src.stop(); } catch {}
    v.src.disconnect();
    v.panner.disconnect();
  }
}

// 古い Safari はコールバック版しかない
function decode(ctx, data) {
  return new Promise((resolve, reject) => {
    const p = ctx.decodeAudioData(data, resolve, reject);
    if (p && p.then) p.then(resolve, reject);
  });
}

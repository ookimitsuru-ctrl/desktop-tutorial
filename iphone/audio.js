// 音の専用スレッド (AudioWorklet)。ゲームが計算した音を受け取って、途切れないように順に鳴らすだけ
class FsOut extends AudioWorkletProcessor {
  constructor() {
    super();
    this.N = 32768; this.buf = new Float32Array(this.N * 2); this.r = 0; this.n = 0;   // 輪になった入れ物 (左右交互)
    this.target = 2048; this.on = false; this.l = 0; this.rr = 0; this.played = 0; this.starved = 0; this.tick = 0; this.live = false; this.gain = 0;
    this.port.onmessage = (e) => {
      const m = e.data;
      if (!m) { this.n = 0; this.on = false; this.played = 0; this.live = false; return; }
      this.target = m.t; const a = m.a; let w = (this.r + this.n) % this.N; const c = Math.min(a.length / 2, this.N - this.n);
      for (let i = 0; i < c; i++) { this.buf[w * 2] = a[i * 2]; this.buf[w * 2 + 1] = a[i * 2 + 1]; w = w + 1 === this.N ? 0 : w + 1; }
      this.n += c; this.live = true;
    };
  }
  process(_, out) {
    const L = out[0][0], R = out[0][1] || out[0][0], k = L.length;
    if (!this.on && this.n >= Math.max(k, this.target * 0.75)) this.on = true;
    for (let i = 0; i < k; i++) {
      if (this.on && this.n > 0) {
        this.l = this.buf[this.r * 2]; this.rr = this.buf[this.r * 2 + 1]; this.r = this.r + 1 === this.N ? 0 : this.r + 1; this.n--; this.played++;
        if (this.gain < 1) this.gain = Math.min(1, this.gain + 1 / 256);
        L[i] = this.l * this.gain; R[i] = this.rr * this.gain;
      } else {   // 間に合わなかった: ブツッと切らずに、短く消す
        if (this.on) { this.on = false; this.starved++; }
        this.gain *= 0.985; L[i] = this.l * this.gain; R[i] = this.rr * this.gain;
      }
    }
    if (++this.tick >= 8) { this.tick = 0; this.port.postMessage({ played: this.played, at: currentTime + k / sampleRate, starved: this.starved, live: this.live }); }
    return true;
  }
}
registerProcessor('fs-out', FsOut);

// GPS と方位（コンパス）・端末の傾き
import { toRad, toDeg, normDeg } from './geo.js';

// 端末の姿勢（W3C の alpha/beta/gamma）から、カメラが向いている方位を出す。
// 立てて持っている時は背面カメラの向き、平らに置いた時は画面の上端の向き。
export function headingFromEuler(alpha, beta, gamma, screenAngle = 0) {
  const x = toRad(beta), y = toRad(gamma), z = toRad(alpha);
  const cX = Math.cos(x), cY = Math.cos(y), cZ = Math.cos(z);
  const sX = Math.sin(x), sY = Math.sin(y), sZ = Math.sin(z);
  const bx = -cZ * sY - sZ * sX * cY; // 背面方向ベクトルの東成分
  const by = -sZ * sY + cZ * sX * cY; // 北成分
  if (Math.hypot(bx, by) > 0.35) return normDeg(toDeg(Math.atan2(bx, by)));
  const tx = -sZ * cX, ty = cZ * cX; // 画面上端の向き
  return normDeg(toDeg(Math.atan2(tx, ty)) + screenAngle);
}

// 背面カメラの仰角（水平=0、上向き=+）
export function elevationFromEuler(beta, gamma) {
  const v = -Math.cos(toRad(beta)) * Math.cos(toRad(gamma));
  return toDeg(Math.asin(Math.max(-1, Math.min(1, v))));
}

const screenAngle = () => (screen.orientation && screen.orientation.angle) || Number(window.orientation) || 0;

export class Sensors extends EventTarget {
  position = null;      // {lat, lng, accuracy, time}
  geoError = null;
  heading = null;       // 0〜360
  headingSource = 'none';
  elevation = null;
  #sx = 0; #sy = 0; #hasAbs = false; #watch = null;

  startGeo() {
    if (!('geolocation' in navigator)) {
      this.geoError = 'このブラウザは位置情報に対応していません';
      this.dispatchEvent(new Event('geo'));
      return;
    }
    if (this.#watch != null) return;
    this.#watch = navigator.geolocation.watchPosition(
      (p) => {
        this.geoError = null;
        this.position = { lat: p.coords.latitude, lng: p.coords.longitude, accuracy: p.coords.accuracy, time: p.timestamp };
        this.dispatchEvent(new Event('geo'));
      },
      (e) => {
        this.geoError = e.code === 1 ? '位置情報の利用が許可されていません' : '位置を取得できません';
        this.dispatchEvent(new Event('geo'));
      },
      { enableHighAccuracy: true, maximumAge: 0, timeout: 20000 },
    );
  }

  // iPhone ではボタンを押した直後（同じ処理の中）でしか許可を求められない
  requestOrientationPermission() {
    const D = window.DeviceOrientationEvent;
    if (D && typeof D.requestPermission === 'function') {
      return D.requestPermission().catch(() => 'denied');
    }
    return Promise.resolve('granted');
  }

  startOrientation() {
    window.addEventListener('deviceorientationabsolute', (e) => this.#onOrient(e, true));
    window.addEventListener('deviceorientation', (e) => this.#onOrient(e, false));
  }

  #onOrient(e, isAbsEvent) {
    if (e.beta != null && e.gamma != null) this.elevation = elevationFromEuler(e.beta, e.gamma);
    let h = null;
    if (typeof e.webkitCompassHeading === 'number' && !Number.isNaN(e.webkitCompassHeading)) {
      h = e.webkitCompassHeading;
      this.headingSource = 'ios';
    } else if ((isAbsEvent || e.absolute) && e.alpha != null) {
      if (isAbsEvent) this.#hasAbs = true;
      else if (this.#hasAbs) return;
      h = headingFromEuler(e.alpha, e.beta || 0, e.gamma || 0, screenAngle());
      this.headingSource = 'abs';
    }
    if (h == null) return;
    // 角度のまま平均すると 359°→0° で暴れるので、ベクトルでなめらかにする
    const k = this.heading == null ? 1 : 0.15;
    this.#sx += (Math.sin(toRad(h)) - this.#sx) * k;
    this.#sy += (Math.cos(toRad(h)) - this.#sy) * k;
    this.heading = normDeg(toDeg(Math.atan2(this.#sx, this.#sy)));
  }
}

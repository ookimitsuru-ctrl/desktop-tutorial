// 位置計算と「距離 → 音量」のルール。DOM に依存しないので Node でもテストできる。

export const HEAR_RADIUS = 500; // これより近づくと聞こえ始める (m)
export const FULL_RADIUS = 50;  // これより近いと音量100% + AR表示 (m)
export const HERE_RADIUS = 15;  // GPS誤差の範囲内 = 「その場にいる」とみなす (m)
const MIN_DB = -30;             // 500m 地点での音量 (dB)。50m で 0dB
const EARTH_R = 6371008.8;

export const toRad = (d) => (d * Math.PI) / 180;
export const toDeg = (r) => (r * 180) / Math.PI;
export const normDeg = (d) => ((d % 360) + 360) % 360;

// target(方位) を heading(向いている方位) から見た相対角度。-180〜180、右がプラス
export function relAngle(target, heading) {
  return normDeg(target - heading + 180) - 180;
}

export function distance(a, b) {
  const p1 = toRad(a.lat), p2 = toRad(b.lat);
  const dp = p2 - p1, dl = toRad(b.lng - a.lng);
  const h = Math.sin(dp / 2) ** 2 + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) ** 2;
  return 2 * EARTH_R * Math.asin(Math.min(1, Math.sqrt(h)));
}

// a から見た b の方位 (北=0, 東=90)
export function bearing(a, b) {
  const p1 = toRad(a.lat), p2 = toRad(b.lat), dl = toRad(b.lng - a.lng);
  const y = Math.sin(dl) * Math.cos(p2);
  const x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
  return normDeg(toDeg(Math.atan2(y, x)));
}

// p から方位 brg に dist メートル進んだ地点
export function destination(p, brg, dist) {
  const d = dist / EARTH_R, t = toRad(brg);
  const p1 = toRad(p.lat), l1 = toRad(p.lng);
  const p2 = Math.asin(Math.sin(p1) * Math.cos(d) + Math.cos(p1) * Math.sin(d) * Math.cos(t));
  const l2 = l1 + Math.atan2(Math.sin(t) * Math.sin(d) * Math.cos(p1), Math.cos(d) - Math.sin(p1) * Math.sin(p2));
  return { lat: toDeg(p2), lng: normDeg(toDeg(l2) + 540) - 180 };
}

// 500m で聞こえ始め、50m で 100%。間はデシベルで直線的に上がる（耳で聞いて自然に近づく感じ）
export function proximityGain(d) {
  if (d >= HEAR_RADIUS) return 0;
  if (d <= FULL_RADIUS) return 1;
  const t = (d - FULL_RADIUS) / (HEAR_RADIUS - FULL_RADIUS);
  const edge = Math.min(1, (HEAR_RADIUS - d) / 25); // 500m の境目でいきなり鳴らないように
  return 10 ** ((MIN_DB * t) / 20) * edge;
}

// 近くにいるほど、方向のある音 → 普通のステレオ再生へ寄せる (0=全部空間, 1=全部ステレオ)
export function directMix(d) {
  if (d <= 10) return 1;
  if (d >= 30) return 0;
  return (30 - d) / 20;
}

export function zone(d) {
  if (d <= FULL_RADIUS) return 'full';
  if (d < HEAR_RADIUS) return 'hear';
  return 'far';
}

export function formatDistance(d) {
  if (d < 1000) return `${Math.round(d)}m`;
  return `${(d / 1000).toFixed(d < 10000 ? 2 : 1)}km`;
}

const COMPASS = ['北', '北東', '東', '南東', '南', '南西', '西', '北西'];
export const compassName = (deg) => COMPASS[Math.round(normDeg(deg) / 45) % 8];

export function relativeName(rel) {
  const a = Math.abs(rel);
  if (a <= 20) return '正面';
  if (a >= 160) return '真後ろ';
  const side = rel > 0 ? '右' : '左';
  if (a < 70) return `${side}前方`;
  if (a <= 110) return side;
  return `${side}後方`;
}

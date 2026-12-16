// 実行: node --test
import test from 'node:test';
import assert from 'node:assert/strict';
import {
  distance, bearing, destination, relAngle, proximityGain, directMix, zone, relativeName,
} from '../js/geo.js';
import { headingFromEuler, elevationFromEuler } from '../js/sensors.js';

const tokyo = { lat: 35.681236, lng: 139.767125 };
const near = (a, b, eps, msg) => assert.ok(Math.abs(a - b) <= eps, `${msg ?? ''} ${a} != ${b} ±${eps}`);

test('distance: 東京駅→皇居(約1.3km)', () => {
  near(distance(tokyo, { lat: 35.685175, lng: 139.752800 }), 1370, 40);
  assert.equal(distance(tokyo, tokyo), 0);
});

test('destination と distance/bearing が往復で一致する', () => {
  for (const brg of [0, 45, 90, 180, 271, 359]) {
    for (const d of [10, 50, 500, 3000]) {
      const p = destination(tokyo, brg, d);
      near(distance(tokyo, p), d, 0.01, 'dist');
      near(relAngle(bearing(tokyo, p), brg), 0, 0.01, 'brg');
    }
  }
});

test('bearing: 東西南北', () => {
  for (const brg of [0, 90, 180, 270]) {
    near(relAngle(bearing(tokyo, destination(tokyo, brg, 200)), brg), 0, 0.01, `${brg}°`);
  }
});

test('relAngle: 右がプラス、-180〜180', () => {
  assert.equal(relAngle(90, 0), 90);
  assert.equal(relAngle(350, 10), -20);
  assert.equal(relAngle(10, 350), 20);
  assert.equal(Math.abs(relAngle(180, 0)), 180);
});

test('proximityGain: 500m で無音、50m 以内で100%、近いほど大きい', () => {
  assert.equal(proximityGain(800), 0);
  assert.equal(proximityGain(500), 0);
  assert.equal(proximityGain(50), 1);
  assert.equal(proximityGain(0), 1);
  assert.ok(proximityGain(499) > 0, '500m の内側に入れば鳴る');
  let prev = 0;
  for (let d = 499; d >= 50; d -= 1) {
    const g = proximityGain(d);
    assert.ok(g >= prev, `単調増加 at ${d}`);
    prev = g;
  }
  near(proximityGain(51), 1, 0.01, '50m の境目で途切れない');
});

test('zone と directMix', () => {
  assert.equal(zone(600), 'far');
  assert.equal(zone(300), 'hear');
  assert.equal(zone(50), 'full');
  assert.equal(directMix(5), 1);
  assert.equal(directMix(40), 0);
  near(directMix(20), 0.5, 1e-9);
});

test('relativeName', () => {
  assert.equal(relativeName(0), '正面');
  assert.equal(relativeName(45), '右前方');
  assert.equal(relativeName(-90), '左');
  assert.equal(relativeName(179), '真後ろ');
});

test('headingFromEuler: 平置きは画面上端、立てると背面カメラの向き', () => {
  near(relAngle(headingFromEuler(0, 0, 0), 0), 0, 1e-6, '平置き・北');
  near(relAngle(headingFromEuler(90, 0, 0), 270), 0, 1e-6, '平置き・反時計回りに90° = 西');
  near(relAngle(headingFromEuler(0, 90, 0), 0), 0, 1e-6, '縦に立てる・背面は北');
  near(relAngle(headingFromEuler(270, 90, 0), 90), 0, 1e-6, '縦に立てる・東を向く');
  near(relAngle(headingFromEuler(0, 45, 0), 0), 0, 1e-6, '45°傾けても向きは同じ');
  near(relAngle(headingFromEuler(0, 0, 0, 90), 90), 0, 1e-6, '平置き・横画面');
});

test('elevationFromEuler', () => {
  near(elevationFromEuler(90, 0), 0, 1e-6, '縦持ちで水平');
  near(elevationFromEuler(120, 0), 30, 1e-6, '上を向く');
  near(elevationFromEuler(0, 0), -90, 1e-6, '平置きは真下');
});

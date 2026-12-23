// TEXER 版: 描画の差し替え一式 (variant.js の X として読み込まれる)
import { Gfx3D } from './gfx3d.js';
import * as W from './world.js';
import * as F from './fx.js';
import * as D from './draw.js';
export const X = {
  TITLE: 'TEXER', SAVE: 'texer.save.v1', Gfx: Gfx3D,
  initWorld: W.init, updateWorld: W.update, drawWorld: W.draw,
  clearFx: F.clear, updateFx: F.update, drawFx: F.draw, boom: F.boom, debris: F.debris,
  drawEnemies: D.enemies, drawWeapons: D.weapons, cockpit: D.cockpitDraw, logo: D.logo, title: D.title, cine: D.cine,
};

// 撮影・テスト用 Chromium の場所 (環境変数 CHROME で上書き可)。見つからなければ playwright の既定に任せる
const fs = require('fs');
module.exports = [process.env.CHROME, '/opt/pw-browsers/chromium', '/opt/pw-browsers/chromium-1194/chrome-linux/chrome']
  .find((p) => p && fs.existsSync(p) && fs.statSync(p).isFile());

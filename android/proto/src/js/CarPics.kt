package jp.okracing.game

import android.graphics.Bitmap

/** 車を選ぶ画面の絵 (12 台)。ページに入れてある 1 枚の絵を、読み込めしだい切り分ける */
internal fun carPics(): List<Bitmap> {
    val cv: dynamic = js("Array.from({ length: 12 }, function () { var c = document.createElement('canvas'); c.width = 288; c.height = 128; return c; })")
    js("var im = new Image(); im.onload = function () { cv.forEach(function (c, k) { c.getContext('2d').drawImage(im, k % 4 * 288, Math.floor(k / 4) * 128, 288, 128, 0, 0, 288, 128); }); }; im.src = window.PROTO_PICS;")
    return List(12) { Bitmap(cv[it]) }
}

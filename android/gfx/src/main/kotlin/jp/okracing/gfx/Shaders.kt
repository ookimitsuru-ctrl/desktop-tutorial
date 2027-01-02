package jp.okracing.gfx

import jp.okracing.core.Rules

/** GLSL ES 3.00 のシェーダー */
internal object Shaders {
    /** 夜のある耐久レースだけ: 前照灯で照らす計算と、暗い空の星 (ほかのゲームのシェーダーには入らない) */
    private const val BEAM = """
uniform float u_night; uniform vec4 u_hl[6];
vec3 beam(vec3 w, vec3 n) {
  float s = 0.0;
  for (int i = 0; i < 3; i++) { vec4 a = u_hl[i * 2]; if (a.w <= 0.0) continue; vec3 r = w - a.xyz; vec3 d = u_hl[i * 2 + 1].xyz; float f = dot(r, d); if (f < 0.2 || f > 190.0) continue;
    float wd = 1.0 + f * 0.40; float q = (dot(r, r) - f * f) / (wd * wd); if (q >= 1.0) continue; s += a.w * (1.0 - q) * (1.0 - q) / (1.0 + f * f * 0.00045) * smoothstep(0.2, 3.0, f) * (0.65 + 0.35 * max(0.0, -dot(n, r) / (length(r) + 0.01))); }
  return vec3(1.0, 0.94, 0.80) * min(s, 1.7);
}
"""
    /** 耐久レースだけ: 仕上げのコントラスト。明るい所を上げ、暗い所を締める。夜は黒がつぶれないように弱める */
    private const val TONE = """
vec3 tone(vec3 c) { c = clamp(c * (1.09 + 0.03 * u_night), 0.0, 1.0); c = mix(c, c * c * (3.0 - 2.0 * c), 0.85 - 0.50 * u_night); return mix(vec3(dot(c, vec3(0.299, 0.587, 0.114))), c, 1.06); }
"""
    private val NIGHT = Rules.ENDURANCE
    private fun String.on(a: String, b: String): String { if (!NIGHT) return this; check(a in this) { "シェーダーの差し替え先がない: $a" }; return replace(a, b) }
    private const val HEAD = "#version 300 es\nprecision highp float;\nprecision highp int;\n"

    /** 立体 (コース・背景・車) の頂点。PAL を付けると頂点の色を色番号として表から引く (車用) */
    fun meshVs(pal: Boolean) = HEAD + (if (pal) "#define PAL\n" else "") + """
layout(location=0) in vec3 a_pos; layout(location=1) in vec4 a_nor; layout(location=2) in vec4 a_col;
uniform mat4 u_vp; uniform mat4 u_model;
#ifdef PAL
uniform vec4 u_pal[${CarModel.PAL}];
#endif
out vec3 v_w; flat out vec3 v_n; out vec4 v_c; flat out int v_m;
void main() {
  vec4 w = u_model * vec4(a_pos, 1.0); v_w = w.xyz; v_n = mat3(u_model) * a_nor.xyz; v_m = int(a_col.a * 255.0 + 0.5);
#ifdef PAL
  v_c = u_pal[int(a_col.b * 255.0 + 0.5)];
#else
  v_c = vec4(a_col.rgb, 0.0);
#endif
  gl_Position = u_vp * w;
}"""

    const val SKY = """
vec3 skyCol(vec3 d) { float t = clamp(d.y, 0.0, 1.0); vec3 c = mix(u_hor, u_zen, pow(t, 0.55)); float s = max(dot(d, u_sun), 0.0); return c + u_sunC * (pow(s, 350.0) * 1.6 + pow(s, 12.0) * 0.14) * u_clear; }
"""
    val meshFs = HEAD + """
in vec3 v_w; flat in vec3 v_n; in vec4 v_c; flat in int v_m;
uniform vec3 u_eye, u_sun, u_sunC, u_ambT, u_ambG, u_hor, u_zen; uniform float u_fog, u_wet, u_clear, u_time, u_alpha;
uniform sampler2D u_noise;
out vec4 o;
""" + (if (NIGHT) BEAM + TONE else "") + SKY + ("""
void main() {
  vec3 E = u_eye - v_w; float dist = length(E); vec3 V = E / dist; vec3 n = normalize(v_n); if (dot(n, V) < 0.0) n = -n;
  vec3 c = v_c.rgb; float gloss = 0.0, spec = 0.0, fres = 0.0;
  if (v_m == 1) {
    float a = texture(u_noise, v_w.xz * 0.16).r, b = texture(u_noise, v_w.xz * 0.027).r;
    c *= 0.90 + 0.13 * a + 0.09 * b; float pud = smoothstep(0.62, 0.40, b) * u_wet;
    c *= mix(1.0, 0.56 - 0.12 * pud + 0.30 * smoothstep(0.5, 0.9, v_c.r), u_wet); fres = u_wet * (0.16 + 0.50 * pud); spec = u_wet * 0.5; gloss = 60.0; if (pud > 0.5) n = vec3(0.0, 1.0, 0.0);
  } else if (v_m == 2) {
    float a = texture(u_noise, v_w.xz * 0.095).r, b = texture(u_noise, v_w.xz * 0.019).r; c *= (0.80 + 0.22 * a + 0.20 * b) * mix(1.0, 0.80, u_wet);
  } else if (v_m == 3) {
    float a = texture(u_noise, v_w.xz * 0.13).r; c *= (0.80 + 0.40 * a) * mix(1.0, 0.72, u_wet);
  } else if (v_m == 4) { spec = 0.55; gloss = 48.0; fres = 0.30; }
  else if (v_m == 7) { spec = 0.9; gloss = 120.0; fres = 0.75; }
  else if (v_m == 6) {
    vec2 q = v_w.xz * 0.02; float a = texture(u_noise, q + vec2(u_time * 0.006, u_time * 0.004)).r + texture(u_noise, q * 2.3 - vec2(u_time * 0.009, 0.0)).r - 1.0;
    n = normalize(vec3(a * 0.22, 1.0, a * 0.17)); fres = 0.85; spec = 0.8; gloss = 90.0; c *= 0.92 + 0.3 * a;
  }
  vec3 L = mix(u_ambG, u_ambT, n.y * 0.5 + 0.5) + u_sunC * max(dot(n, u_sun), 0.0);
  vec3 r = v_m == 5 ? mix(c * L, c, max(v_c.a, 0.75)) : v_m == 8 ? c * mix(vec3(1.0), L, 0.55) : mix(c * L, c, v_c.a);
  if (fres > 0.0) { vec3 R = reflect(-V, n); float f = pow(1.0 - max(dot(n, V), 0.0), v_m == 6 ? 3.0 : 4.0); vec3 sk = R.y > 0.0 ? mix(u_hor, u_zen, pow(R.y, 0.55)) : mix(u_hor, vec3(0.25, 0.30, 0.24), min(1.0, -R.y * 4.0));
    r = mix(r, sk, min(1.0, fres * (0.12 + 0.88 * f))); r += u_sunC * u_clear * spec * pow(max(dot(R, u_sun), 0.0), gloss); }
  float fog = 1.0 - exp(-dist * u_fog); if (v_m == 8) fog *= 0.35;
  o = vec4(mix(r, u_hor, clamp(fog, 0.0, 1.0)), u_alpha);
}""").on("u_sunC * max(dot(n, u_sun), 0.0);", "u_sunC * max(dot(n, u_sun), 0.0); if (u_night > 0.01) { if (v_m == 8) c *= 1.0 - 0.9 * u_night; else L += beam(v_w, n) * u_night; }")
        .on("o = vec4(mix(r, u_hor, clamp(fog, 0.0, 1.0)), u_alpha);", "o = vec4(tone(mix(r, u_hor, clamp(fog, 0.0, 1.0))), u_alpha);")

    /** 空: 画面いっぱいの三角形 1 枚 */
    val skyVs = HEAD + """
uniform vec3 u_f, u_r, u_u; out vec3 v_d;
void main() { vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0); v_d = u_f + u_r * p.x + u_u * p.y; gl_Position = vec4(p, 1.0, 1.0); }"""
    val skyFs = (HEAD + """
in vec3 v_d; uniform vec3 u_sun, u_sunC, u_hor, u_zen; uniform float u_clear; out vec4 o;
""" + SKY + """void main() { o = vec4(skyCol(normalize(v_d)), 1.0); }""").on("out vec4 o;", "uniform float u_night; $TONE out vec4 o;").on("vec4(skyCol(normalize(v_d)), 1.0)", "vec4(tone(skyCol(normalize(v_d))), 1.0)")
        .on("1.0); }", "1.0); if (u_night > 0.3) { vec3 d = normalize(v_d); if (d.y > 0.02) { vec2 q = d.xz / (d.y + 0.35) * 70.0; vec2 c = floor(q); float h = fract(sin(dot(c, vec2(12.99, 78.23))) * 43758.5); if (h > 0.965) { float r = length(q - c - 0.5); o.rgb += vec3(0.9, 0.93, 1.0) * (1.0 - smoothstep(0.05, 0.22, r)) * (h - 0.965) * 26.0 * (u_night - 0.3) * u_clear; } } } }")

    /** 影: 一色で塗る (重なりはステンシルで 1 回だけ) */
    val flatVs = HEAD + """
layout(location=0) in vec3 a_pos; uniform mat4 u_vp; uniform mat4 u_model; void main() { gl_Position = u_vp * (u_model * vec4(a_pos, 1.0)); }"""
    val flatFs = HEAD + "uniform vec4 u_col; out vec4 o; void main() { o = u_col; }"

    /** 煙・火花・タイヤ痕・ガイドの線・雨。色は乗算済みアルファ。uv.z: 0=ぼけた丸 0.5=はっきりした丸 1=帯 (横だけぼかす) */
    val fxVs = HEAD + """
layout(location=0) in vec3 a_pos; layout(location=1) in vec4 a_uv; layout(location=2) in vec4 a_col; uniform mat4 u_vp; out vec3 v_uv; out vec4 v_c;
void main() { v_uv = a_uv.xyz; v_c = a_col; gl_Position = u_vp * vec4(a_pos, 1.0); }"""
    val fxFs = HEAD + """
in vec3 v_uv; in vec4 v_c; uniform float u_alpha; out vec4 o;
void main() { float r = length(v_uv.xy); float a = v_uv.z < 0.25 ? 1.0 - smoothstep(0.15, 1.0, r) : v_uv.z < 0.75 ? 1.0 - smoothstep(0.82, 1.0, r) : 1.0 - smoothstep(0.55, 1.0, abs(v_uv.x)); o = v_c * (a * u_alpha); }"""
}

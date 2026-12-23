// TEXER の描画エンジン: テクスチャ + 法線マップ + 影 + 環境反射 + 選択的ブルーム (WebGL1)
//  描画関数はキューに積むだけで、beginHud() でまとめて描く (影 → 不透明 → 空 → 爆炎 → 発光)
//  レイヤー: scene (RGB=トーンマップ済みの絵 / A=にじませる量) と glow (加算の光、残光つき) が深度バッファを共有する
import { Gfx, program, VS_QUAD } from '../gfx.js';
import { image, loadImages } from './assets.js';

const PREC = `
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
`;
const VS_SOLID = `
attribute vec3 aPos; attribute vec3 aN; attribute vec4 aT; attribute vec2 aUV; attribute vec4 aC;
uniform mat3 uR, uRN, uV; uniform vec3 uO, uCam; uniform vec4 uP; uniform vec2 uBend; uniform vec3 uSR, uSU, uSL, uSC; uniform vec3 uSE;
varying vec3 vW, vN, vT, vS; varying float vH, vZ; varying vec2 vUV; varying vec4 vC;
void main(){
  vec3 w=uR*aPos+uO; vec3 v=uV*(w-uCam);
  v.xy+=uBend*v.z*v.z;
  gl_Position=vec4(v.x*uP.x, v.y*uP.y, uP.z*v.z+uP.w, v.z);
  vW=w; vZ=v.z; vN=uRN*aN; vT=uRN*aT.xyz; vH=aT.w<0.0?-1.0:1.0; vUV=aUV; vC=aC;
  vec3 s=w-uSC; vS=vec3(dot(s,uSR)*uSE.x+0.5, dot(s,uSU)*uSE.x+0.5, 0.5-dot(s,uSL)*uSE.y);
}`;
const FS_SOLID = (shadow) => PREC + `
varying vec3 vW, vN, vT, vS; varying float vH, vZ; varying vec2 vUV; varying vec4 vC;
uniform sampler2D uC, uN; uniform samplerCube uEnv; ${shadow ? 'uniform sampler2D uSh; uniform float uShT;' : ''}
uniform vec3 uCam, uSun, uSunC, uAmbU, uAmbD, uTint, uGlow, uFogC, uSE; uniform vec4 uMat; uniform vec4 uFog; uniform vec2 uFl, uHead; uniform float uCrack;
uniform vec4 uLp[4]; uniform vec3 uLc[4];
${shadow ? `float sd(vec2 p,float z){ vec4 t=texture2D(uSh,p); return step(z, dot(t.rgb,vec3(1.0,1.0/255.0,1.0/65025.0))); }
float shade(float nl){
  vec2 q=abs(vS.xy-0.5); if(max(q.x,q.y)>0.49||vS.z>0.995) return 1.0;
  float z=vS.z-0.0012-0.0025*(1.0-nl); vec2 o=vec2(uShT,uShT*0.45);
  float s=sd(vS.xy,z)*0.28+(sd(vS.xy+o,z)+sd(vS.xy-o,z)+sd(vS.xy+vec2(-o.y,o.x),z)+sd(vS.xy+vec2(o.y,-o.x),z))*0.18;
  return mix(s,1.0,smoothstep(0.40,0.49,max(q.x,q.y)));
}` : 'float shade(float nl){ return 1.0; }'}
vec3 env(vec3 r,float b){ r.xz=vec2(r.x*uHead.x-r.z*uHead.y, r.x*uHead.y+r.z*uHead.x); vec3 e=textureCube(uEnv,r,b).rgb; return e*e*3.0; }
void main(){
  vec4 t=texture2D(uN,vUV); vec3 tc=texture2D(uC,vUV).rgb; tc*=tc;
  vec3 N=normalize(vN), T=normalize(vT), B=cross(N,T)*vH;
  vec2 b=(t.xy*2.0-1.0)*uMat.x;
  N=normalize(N+T*b.x+B*b.y);
  vec3 V=normalize(uCam-vW);
  float gl=t.w*uMat.y; vec3 vc=vC.rgb*vC.rgb;
  float em=vC.a;
  vec3 alb=tc*vc*uTint*(1.0-em);
  float nl=max(dot(N,uSun),0.0), sh=nl>0.0?shade(nl):0.0;
  vec3 H=normalize(V+uSun); float ex=exp2(2.0+8.0*gl);
  float sp=pow(max(dot(N,H),0.0),ex)*(ex+8.0)*0.03;
  float fr=1.0-max(dot(N,V),0.0); fr*=fr; fr*=fr;
  vec3 F=mix(vec3(0.04),alb*1.3+0.02,uMat.z); F+=(1.0-F)*fr*(0.15+0.6*gl)*(1.0-em);
  vec3 sun=uSunC*nl*sh;
  vec3 dif=alb*(1.0-0.55*uMat.z);
  vec3 col=dif*(mix(uAmbD,uAmbU,N.y*0.5+0.5)+sun);
  col+=F*(sun*sp + env(reflect(-V,N),(1.0-gl)*4.5));
  for(int i=0;i<4;i++){ vec3 l=uLp[i].xyz-vW; float d2=dot(l,l); float a=max(1.0-d2*uLp[i].w,0.0); if(a>0.0){ l*=inversesqrt(d2+0.001); col+=uLc[i]*(a*a)*(dif*max(dot(N,l),0.0)+F*pow(max(dot(N,normalize(V+l)),0.0),ex)*(ex+8.0)*0.02); } }
  vec3 e=tc*t.z*uMat.w*(1.0-uCrack)*uTint + uGlow*t.z*uCrack*3.0;
  vec3 ev=vc*uGlow*em*(1.3+1.1*(1.0-fr));
  col+=e+ev;
  float bl=max(max(e.r,max(e.g,e.b))*0.7, em);
  if(uFog.y>0.0){ float f=clamp((vZ-uFog.x)*uFog.y,0.0,1.0); f=1.0-(1.0-f)*(1.0-f); vec3 r=-V; r.xz=vec2(r.x*uHead.x-r.z*uHead.y, r.x*uHead.y+r.z*uHead.x); vec3 k=textureCube(uEnv,r,1.5).rgb; k*=k; k*=k; vec3 fc=uFogC+0.62*k/(1.18-min(k,vec3(0.9)))*uFog.z; col=mix(col,fc,f*uFog.w); bl*=1.0-f*uFog.w; }
  col=mix(col,vec3(2.2,1.9,1.7),uFl.x*0.75); bl=max(bl,uFl.x*0.6);
  col*=1.0+col*0.12; col=col/(col+0.62);
  gl_FragColor=vec4(sqrt(col*1.18),bl*uFl.y);
}`;
const VS_DEPTH = `
attribute vec3 aPos; uniform mat3 uR; uniform vec3 uO, uSR, uSU, uSL, uSC, uSE; varying float vD;
void main(){ vec3 s=uR*aPos+uO-uSC; vD=0.5-dot(s,uSL)*uSE.y; gl_Position=vec4(dot(s,uSR)*uSE.x*2.0, dot(s,uSU)*uSE.x*2.0, clamp(vD,0.0,1.0)*2.0-1.0, 1.0); }`;
const FS_DEPTH = PREC + `
varying float vD; void main(){ vec3 e=fract(clamp(vD,0.0,0.9999)*vec3(1.0,255.0,65025.0)); e.xy-=e.yz/255.0; gl_FragColor=vec4(e,1.0); }`;

// 高さ [左 1/3] → 法線 + 発光 [中] + 光沢 [右]
const FS_NRM = PREC + `
varying vec2 vUv; uniform sampler2D uT; uniform vec2 uS;
float h(vec2 p){ return texture2D(uT,vec2(fract(p.x)/3.0,fract(p.y))).r; }
void main(){
  vec2 p=vUv, d=vec2(uS.x,0.0);
  float gx=h(p-d.xy)-h(p+d.xy), gy=h(p-d.yx)-h(p+d.yx);
  vec3 n=normalize(vec3(vec2(gx,gy)*uS.y,1.0));
  gl_FragColor=vec4(n.xy*0.5+0.5, texture2D(uT,vec2((p.x+1.0)/3.0,p.y)).r, texture2D(uT,vec2((p.x+2.0)/3.0,p.y)).r);
}`;
// 環境キューブマップの 1 面 (空 + 太陽の照り返し + 地面の色)
const FS_CUBE = PREC + `
varying vec2 vUv; uniform sampler2D uSky; uniform vec3 uA,uB,uCx,uSun,uSunC,uUp,uDn,uHz; uniform float uYaw,uK;
void main(){
  vec2 s=vUv*2.0-1.0; vec3 d=normalize(uA+uB*s.x+uCx*s.y);
  float lo=atan(d.x,d.z)-uYaw; vec3 c=texture2D(uSky,vec2(fract(lo/6.2831853),acos(clamp(d.y,-1.0,1.0))/3.14159265)).rgb*uK;
  c+=mix(uDn,uUp,smoothstep(-0.35,0.35,d.y))+uHz*exp(-d.y*d.y*30.0);
  float k=max(dot(d,uSun),0.0); c+=uSunC*(pow(k,90.0)*0.9+pow(k,9.0)*0.10);
  gl_FragColor=vec4(sqrt(clamp(c,0.0,1.0)),1.0);
}`;
const VS_SKY = `
attribute vec3 aPos; attribute vec2 aUV; uniform mat3 uV; uniform vec4 uP; uniform vec2 uHead; varying vec2 vUV; varying vec3 vD;
void main(){ vec3 d=aPos; vD=d; d.xz=vec2(d.x*uHead.x+d.z*uHead.y,-d.x*uHead.y+d.z*uHead.x); vec3 v=uV*d; gl_Position=vec4(v.x*uP.x,v.y*uP.y,v.z*0.99999,v.z); vUV=aUV; }`;
const FS_SKY = PREC + `
varying vec2 vUV; varying vec3 vD; uniform sampler2D uSky; uniform vec3 uSun,uSunC,uUp,uDn,uHz; uniform float uYaw,uK;
void main(){
  vec3 c=texture2D(uSky,vec2(fract(vUV.x-uYaw/6.2831853),vUV.y)).rgb; float st=smoothstep(0.35,0.9,min(c.r,min(c.g,c.b)));
  vec3 d=normalize(vD); c=c*uK+mix(uDn,uUp,smoothstep(-0.35,0.35,d.y))+uHz*exp(-d.y*d.y*30.0);
  float k=max(dot(d,uSun),0.0); c+=uSunC*(smoothstep(0.99965,0.9998,k)*2.5+pow(k,1400.0)*0.8+pow(k,60.0)*0.10+pow(k,7.0)*0.05);
  gl_FragColor=vec4(c,st*0.5+smoothstep(0.9990,0.9998,k));
}`;
// 惑星 (無限遠に置く球)。uOp: x=大気の濃さ y=夜の灯り z=海の照り返し
const VS_PLANET = `
attribute vec3 aPos; attribute vec2 aUV; uniform mat3 uV,uR; uniform vec3 uO; uniform vec4 uP; uniform vec2 uHead; varying vec2 vUV; varying vec3 vN,vP;
void main(){ vec3 n=uR*aPos; vec3 d=n*uO.z*1.0; vN=n; vP=n; d+=vec3(uO.x,uO.y,0.0)+vec3(0.0,0.0,1.0); vP=d; d.xz=vec2(d.x*uHead.x+d.z*uHead.y,-d.x*uHead.y+d.z*uHead.x); vec3 v=uV*d; gl_Position=vec4(v.x*uP.x,v.y*uP.y,v.z*(0.99990+0.00005*n.z),v.z); vUV=aUV; }`;
const FS_PLANET = PREC + `
varying vec2 vUV; varying vec3 vN,vP; uniform sampler2D uC,uN; uniform vec3 uSun,uSunC,uAtm; uniform vec4 uOp;
void main(){
  vec3 N=normalize(vN),V=normalize(-vP); vec3 c=texture2D(uC,vUV).rgb; c*=c; vec3 m=uOp.y>0.0?texture2D(uN,vUV).rgb:vec3(0.0);
  float l=dot(N,uSun), d=smoothstep(-0.12,1.0,l)*1.15, rim=1.0-max(dot(N,V),0.0);
  vec3 col=c*uSunC*d*1.5 + vec3(0.004,0.006,0.010)*c*4.0;
  col+=uSunC*pow(max(dot(N,normalize(V+uSun)),0.0),160.0)*m.g*uOp.z*smoothstep(0.0,0.2,l);
  col+=vec3(1.0,0.62,0.28)*m.r*uOp.y*smoothstep(0.12,-0.1,l);
  col+=uAtm*uOp.x*pow(rim,2.6)*(smoothstep(-0.35,0.5,l)*1.6+0.03);
  col=col/(col+0.62)*1.18;
  gl_FragColor=vec4(sqrt(col),pow(rim,4.0)*smoothstep(-0.1,0.5,l)*0.35);
}`;
const FS_RING = PREC + `
varying vec2 vUV; varying vec3 vP; uniform sampler2D uC; uniform vec3 uSun,uSunC,uO,uNr;
void main(){
  vec3 c=texture2D(uC,vec2(vUV.x,0.25)).rgb; float a=texture2D(uC,vec2(vUV.x,0.75)).r;
  vec3 q=vP-vec3(uO.x,uO.y,1.0); float b=dot(q,uSun), cc=dot(q,q)-uO.z*uO.z*0.98, dd=b*b-cc; float s=(dd>0.0&&b<0.0)?smoothstep(0.0,uO.z*uO.z*0.1,dd):0.0;
  float lit=(0.35+0.65*abs(dot(uNr,uSun)))*(1.0-s*0.94);
  c=c*c*uSunC*lit*1.5; c=sqrt(c/(c+0.62)*1.18);
  gl_FragColor=vec4(c*a,a);
}`;
// ワープのトンネル
const FS_TUNNEL = PREC + `
varying vec2 vUV; varying float vZ; uniform sampler2D uT; uniform vec4 uK; uniform vec3 uA,uB;
void main(){
  float z=vUV.y; vec3 a=texture2D(uT,vec2(vUV.x*2.0+z*0.10,z*0.55+uK.x)).rgb, b=texture2D(uT,vec2(vUV.x*3.0-z*0.16+0.37,z*0.9+uK.y)).rgb;
  float s=a.r*0.82+b.r*0.52, g=a.g*b.b*1.2; float far=smoothstep(60.0,820.0,vZ), nr=smoothstep(8.0,70.0,vZ);
  vec3 c=mix(uA,uB,clamp(b.b*1.4-0.2,0.0,1.0));
  vec3 col=c*(g*0.34+s*s*0.55)*(0.30+0.85*far)+vec3(0.8,0.92,1.0)*pow(s,3.0)*0.5*(0.3+far);
  float q=smoothstep(110.0,640.0,vZ); col=mix(col,vec3(0.034,0.10,0.27)+col*0.3,q);   // 奥は模様を消して一様な光に
  col*=nr*uK.z; col=col/(col+0.7)*1.25;
  gl_FragColor=vec4(sqrt(col),s*s*0.22*uK.z*(1.0-far));
}`;
// 爆炎 (連番 2 コマを混ぜる、乗算済みアルファ) / 発光スプライト (加算)
const VS_SPR = `
attribute vec3 aPos; attribute vec4 aUV; attribute vec4 aC; attribute float aM; varying vec4 vUV; varying vec4 vC; varying float vM;
void main(){ vUV=aUV; vC=aC; vM=aM; gl_Position=vec4(aPos,1.0); }`;
const FS_FIRE = PREC + `
varying vec4 vUV; varying vec4 vC; varying float vM; uniform sampler2D uT;
void main(){
  vec4 a=vec4(texture2D(uT,vUV.xy).rgb,texture2D(uT,vUV.xy+vec2(0.0,0.5)).r), b=vec4(texture2D(uT,vUV.zw).rgb,texture2D(uT,vUV.zw+vec2(0.0,0.5)).r);
  a=mix(a,b,vM); vec3 c=vC.r<0.0?mix(a.bgr,a.rgb,0.12):a.rgb;   // 負の赤 = 青い炎 (赤と青を入れ替え)
  gl_FragColor=vec4(c*abs(vC.rgb)*vC.a, a.a*vC.a);
}`;
const FS_ADD = PREC + `
varying vec4 vUV; varying vec4 vC; varying float vM; uniform sampler2D uT;
void main(){ float t=texture2D(uT,vUV.xy).r; vec3 c=vC.rgb*t*vC.a; c+=vec3(max(t-0.72,0.0)*2.2*vC.a)*vM; gl_FragColor=vec4(c,1.0); }`;

const FS_TRAIL = PREC + `
varying vec2 vUv; uniform sampler2D uW,uPrev; uniform float uDecay;
void main(){ vec3 p=texture2D(uPrev,vUv).rgb*uDecay-vec3(1.6/255.0); gl_FragColor=vec4(max(texture2D(uW,vUv).rgb,max(p,vec3(0.0))),1.0); }`;
const FS_PRE = PREC + `
varying vec2 vUv; uniform sampler2D uS,uT,uH; uniform vec2 uTx; uniform float uDim;
vec3 s(vec2 u){ vec4 a=texture2D(uS,u); float l=max(a.r,max(a.g,a.b)); return (a.rgb*(a.a*0.95+max(l-0.86,0.0)*1.3)+texture2D(uT,u).rgb*0.85)*uDim+texture2D(uH,u).rgb*0.55; }
void main(){ gl_FragColor=vec4((s(vUv+uTx*vec2(-1.0,-1.0))+s(vUv+uTx*vec2(1.0,-1.0))+s(vUv+uTx*vec2(-1.0,1.0))+s(vUv+uTx))*0.3,1.0); }`;
const FS_FINAL = PREC + `
varying vec2 vUv; uniform sampler2D uS,uT,uH,uB0,uB1,uB2; uniform vec4 uFlash; uniform vec3 uTint,uSh,uHi; uniform vec2 uTx;
uniform float uAber,uGlitch,uTime,uVig,uBloom,uDim,uBlur,uRes,uSat;
float hash(vec2 p){ return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453); }
float L(vec3 c){ return dot(c,vec3(0.3,0.59,0.11)); }
vec3 aa(vec2 u){                                 // 簡易 FXAA
  vec3 m=texture2D(uS,u).rgb; float a=L(texture2D(uS,u+uTx*vec2(-1.0,-1.0)).rgb),b=L(texture2D(uS,u+uTx*vec2(1.0,-1.0)).rgb),c=L(texture2D(uS,u+uTx*vec2(-1.0,1.0)).rgb),d=L(texture2D(uS,u+uTx).rgb),l=L(m);
  float lo=min(l,min(min(a,b),min(c,d))),hi=max(l,max(max(a,b),max(c,d))); if(hi-lo<max(0.03,hi*0.11)) return m;
  vec2 g=vec2(-((a+b)-(c+d)),((a+c)-(b+d))); float r=max((a+b+c+d)*0.03,0.008); g=clamp(g/(min(abs(g.x),abs(g.y))+r),-8.0,8.0)*uTx;
  vec3 p=0.5*(texture2D(uS,u-g*0.1667).rgb+texture2D(uS,u+g*0.1667).rgb), q=p*0.5+0.25*(texture2D(uS,u-g*0.5).rgb+texture2D(uS,u+g*0.5).rgb); float t=L(q);
  return (t<lo||t>hi)?p:q; }
void main(){
  vec2 uv=vUv; float tk=floor(uTime*20.0);
  if(uGlitch>0.001){ float row=floor(uv.y*34.0); uv.x+=(hash(vec2(row*1.7,tk+3.0))-0.5)*uGlitch*0.05*step(0.80,hash(vec2(row,tk))); }
  vec2 d=uv-0.5; float r2=dot(d,d); vec2 off=d*(uAber*(0.2+r2*2.6));
  vec3 s;
  if(uBlur>0.002){ float j=hash(gl_FragCoord.xy+tk)*0.18; vec2 q=d*(-uBlur*r2*2.4); s=vec3(0.0); for(int i=0;i<6;i++) s+=texture2D(uS,uv+q*(float(i)/5.0+j)).rgb; s/=6.0; }
  else { s=aa(uv); if(uAber>0.0004){ s.r=mix(s.r,texture2D(uS,uv+off).r,0.8); s.b=mix(s.b,texture2D(uS,uv-off).b,0.8); } }
  s*=uDim;
  vec3 g=vec3(texture2D(uT,uv+off).r,texture2D(uT,uv).g,texture2D(uT,uv-off).b)*uDim;
  vec3 bl=texture2D(uB0,uv).rgb*0.5+texture2D(uB1,uv).rgb*0.85+texture2D(uB2,uv).rgb*1.15;
  g=1.0-exp(-(g*1.25+bl*uBloom));
  s=1.0-(1.0-s)*(1.0-g);
  // カラーグレーディング: 彩度 → 影と光の色 → コントラスト
  float l=L(s); s=mix(vec3(l),s,uSat); s*=mix(uSh,uHi,smoothstep(0.0,0.75,l))*uTint; s=mix(s,s*s*(3.0-2.0*s),0.30);
  s*=1.0-uVig*smoothstep(0.25,0.95,length(d*vec2(1.0,1.15))*1.45);
  s+=(hash(uv*uRes+fract(uTime)*61.0)-0.5)*0.022*(1.0-l*0.6);
  vec3 h=texture2D(uH,uv).rgb; h=1.0-exp(-h*1.35); vec2 k=uTx*2.2; vec3 e=max(max(texture2D(uH,uv+k).rgb,texture2D(uH,uv-k).rgb),max(texture2D(uH,uv+vec2(k.x,-k.y)).rgb,texture2D(uH,uv+vec2(-k.x,k.y)).rgb)); s*=1.0-0.62*min(1.0,1.6*max(max(h.r,max(h.g,h.b)),max(e.r,max(e.g,e.b))));   // HUD の線のまわりを暗く縁取り、明るい背景でも読めるように
  s=1.0-(1.0-s)*(1.0-h);
  s=mix(s,uFlash.rgb,clamp(uFlash.a,0.0,1.0)*0.85);
  gl_FragColor=vec4(s,1.0);
}`;

// 材質: n=凹凸の強さ g=光沢 m=金属度 e=発光テクスチャの強さ
export const MATS = {
  hull: { n: 1.0, g: 0.95, m: 0.72, e: 3.2 }, wall: { n: 1.15, g: 0.8, m: 0.6, e: 4.2 }, deck: { n: 1.2, g: 0.8, m: 0.55, e: 4.6 },
  tower: { n: 0.9, g: 0.95, m: 0.45, e: 3.6 }, rock: { n: 1.25, g: 0.42, m: 0.0, e: 0 },
};
const I3 = new Float32Array([1, 0, 0, 0, 1, 0, 0, 0, 1]);
const SHN = 1024, MAXS = 700, SF = 12;

export class Gfx3D extends Gfx {
  constructor(canvas) {
    super(canvas);
    const gl = this.gl; this.tex3d = true; this.ready = false; this.gen = (Gfx3D.gen = (Gfx3D.gen || 0) + 1);
    this.aniso = gl.getExtension('EXT_texture_filter_anisotropic') || gl.getExtension('WEBKIT_EXT_texture_filter_anisotropic');
    const A = ['aPos', 'aN', 'aT', 'aUV', 'aC'];
    this.pSolid = [program(gl, VS_SOLID, FS_SOLID(false), A), program(gl, VS_SOLID, FS_SOLID(true), A)];
    this.pDepth = program(gl, VS_DEPTH, FS_DEPTH, ['aPos']);
    this.pNrm = program(gl, VS_QUAD, FS_NRM, ['aPos']); this.pCube = program(gl, VS_QUAD, FS_CUBE, ['aPos']);
    this.pSky = program(gl, VS_SKY, FS_SKY, ['aPos', 'aUV']); this.pPlanet = program(gl, VS_PLANET, FS_PLANET, ['aPos', 'aUV']); this.pRing = program(gl, VS_PLANET, FS_RING, ['aPos', 'aUV']);
    this.pTunnel = program(gl, VS_SOLID, FS_TUNNEL, A);
    this.pFire = program(gl, VS_SPR, FS_FIRE, ['aPos', 'aUV', 'aC', 'aM']); this.pAdd = program(gl, VS_SPR, FS_ADD, ['aPos', 'aUV', 'aC', 'aM']);
    this.pTrail3 = program(gl, VS_QUAD, FS_TRAIL, ['aPos']); this.pPre3 = program(gl, VS_QUAD, FS_PRE, ['aPos']); this.pFinal3 = program(gl, VS_QUAD, FS_FINAL, ['aPos']);
    // スプライト用バッファ (爆炎 / 発光)
    this.spr = [0, 1].map(() => ({ n: 0, v: new Float32Array(MAXS * 4 * SF), o: [] })); this.sbo = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, this.sbo); gl.bufferData(gl.ARRAY_BUFFER, MAXS * 4 * SF * 4, gl.DYNAMIC_DRAW);
    this._sky(); this.T = {}; this.solids = new Set();
    this.q = []; this.qn = 0; this.cq = []; this.lights = []; this.planets = [];
    this.head = 0; this.shadows = true; this.phase = '';
    this.env3 = { sun: [0.4, 0.6, -0.5], sunC: [1.6, 1.5, 1.4], up: [0.1, 0.12, 0.16], dn: [0.05, 0.05, 0.06], fogC: [0, 0, 0], fogK: 1, sky: 'sky_belt', skyK: 1, yaw: 0, skyUp: [0, 0, 0], skyDn: [0, 0, 0], envK: 1, shC: [0, 0, 70], shE: 80, shZ: 160, grade: [[1, 1, 1], [1, 1, 1], 1] };
    this.tun = 0; this.fx.blur = 0; this.fogMax = 1;
    this._target('shadow', SHN, SHN, true);
  }
  load(onP) { return loadImages(onP).then(() => { this._materials(); this.ready = true; }); }
  _target(name, w, h, depth) {
    const old = this.targets[name], t = super._target(name, w, h), gl = this.gl;
    if (depth && t !== old) { t.rb = gl.createRenderbuffer(); gl.bindRenderbuffer(gl.RENDERBUFFER, t.rb); gl.renderbufferStorage(gl.RENDERBUFFER, gl.DEPTH_COMPONENT16, w, h); gl.bindFramebuffer(gl.FRAMEBUFFER, t.fbo); gl.framebufferRenderbuffer(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.RENDERBUFFER, t.rb); }
    return t;
  }
  _depthBuffers() {}   // 深度は scene と world で共有する (下で付ける)
  _applySize() {
    const o = this.targets.world;
    super._applySize();
    const t = this.targets, gl = this.gl;
    if (t.world === o) return;
    if (this.zrb) gl.deleteRenderbuffer(this.zrb);
    this._target('scene', this.W, this.H);
    this.zrb = gl.createRenderbuffer(); gl.bindRenderbuffer(gl.RENDERBUFFER, this.zrb); gl.renderbufferStorage(gl.RENDERBUFFER, gl.DEPTH_STENCIL, this.W, this.H);
    for (const n of ['scene', 'world']) { gl.bindFramebuffer(gl.FRAMEBUFFER, t[n].fbo); gl.framebufferRenderbuffer(gl.FRAMEBUFFER, gl.DEPTH_STENCIL_ATTACHMENT, gl.RENDERBUFFER, this.zrb); }
    this._target('obj', 2, 2); this._target('o1a', 2, 2); this._target('o1b', 2, 2); this._target('o2a', 2, 2); this._target('o2b', 2, 2); // WIRED 専用のレイヤーは使わない
  }

  // ---------- テクスチャ ----------
  tex(name) { // 必要になった時に GPU へ送る
    if (this.T[name]) return this.T[name];
    const gl = this.gl, im = image(name); if (!im) return null; const t = this.T[name] = { tex: gl.createTexture(), w: im.width, h: im.height };
    gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, t.tex); gl.pixelStorei(gl.UNPACK_COLORSPACE_CONVERSION_WEBGL, gl.NONE);
    const po2 = (im.width & (im.width - 1)) === 0 && (im.height & (im.height - 1)) === 0;
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, gl.RGB, gl.UNSIGNED_BYTE, im);
    const mip = po2 && !/^(sky|fire|spr|ring)/.test(name), rep = po2 && !/^(fire|spr|ring|gas|earth)/.test(name);
    if (mip) gl.generateMipmap(gl.TEXTURE_2D);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, mip ? gl.LINEAR_MIPMAP_LINEAR : gl.LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, rep ? gl.REPEAT : gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, rep && !/^sky/.test(name) ? gl.REPEAT : gl.CLAMP_TO_EDGE);
    if (mip && this.aniso) gl.texParameterf(gl.TEXTURE_2D, this.aniso.TEXTURE_MAX_ANISOTROPY_EXT, 4);
    return t;
  }
  free(name) { const t = this.T[name]; if (t) { this.gl.deleteTexture(t.tex); delete this.T[name]; } }
  _materials() {
    const gl = this.gl;
    for (const m in MATS) {
      this.tex(m + '_c'); const src = this.tex(m + '_h'), n = src.h;
      gl.bindTexture(gl.TEXTURE_2D, src.tex); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
      const t = this._target('n_' + m, n, n); this._bind(t); this._fs(this.pNrm); this._tex(0, src);
      gl.uniform1i(this.pNrm.u.uT, 0); gl.uniform2f(this.pNrm.u.uS, 1 / n, m === 'rock' ? 7 : 3.4); gl.disable(gl.BLEND); gl.disable(gl.DEPTH_TEST); this._draw();
      gl.bindTexture(gl.TEXTURE_2D, t.tex); gl.generateMipmap(gl.TEXTURE_2D);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.REPEAT); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.REPEAT);
      if (this.aniso) gl.texParameterf(gl.TEXTURE_2D, this.aniso.TEXTURE_MAX_ANISOTROPY_EXT, 4);
      this.free(m + '_h');
    }
    this.tex('fire'); this.tex('spr');
  }
  // 空の球と環境キューブマップ
  _sky() {
    const gl = this.gl, N = 48, M = 24, v = [], ix = [];
    for (let j = 0; j <= M; j++) for (let i = 0; i <= N; i++) { const lo = i / N * Math.PI * 2, la = Math.PI / 2 - j / M * Math.PI; v.push(Math.cos(la) * Math.sin(lo), Math.sin(la), Math.cos(la) * Math.cos(lo), i / N, j / M); }
    for (let j = 0; j < M; j++) for (let i = 0; i < N; i++) { const a = j * (N + 1) + i, b = a + N + 1; ix.push(a, b, a + 1, a + 1, b, b + 1); }
    this.skyV = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, this.skyV); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(v), gl.STATIC_DRAW);
    this.skyI = gl.createBuffer(); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.skyI); gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new Uint16Array(ix), gl.STATIC_DRAW); this.skyN = ix.length;
    // 惑星の環 (xz 平面、半径方向 = u)
    const r = [], K = 96; for (let i = 0; i <= K; i++) { const a = i / K * Math.PI * 2; for (const [q, u] of [[1.28, 0], [2.25, 1]]) r.push(Math.sin(a) * q, 0, Math.cos(a) * q, u, i / K); }
    this.ringV = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, this.ringV); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(r), gl.STATIC_DRAW); this.ringN = (K + 1) * 2;
    this.cube = gl.createTexture(); gl.bindTexture(gl.TEXTURE_CUBE_MAP, this.cube);
    for (let i = 0; i < 6; i++) gl.texImage2D(gl.TEXTURE_CUBE_MAP_POSITIVE_X + i, 0, gl.RGBA, 64, 64, 0, gl.RGBA, gl.UNSIGNED_BYTE, null);
    gl.texParameteri(gl.TEXTURE_CUBE_MAP, gl.TEXTURE_MIN_FILTER, gl.LINEAR); gl.texParameteri(gl.TEXTURE_CUBE_MAP, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_CUBE_MAP, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_CUBE_MAP, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    this.cubeF = gl.createFramebuffer();
  }
  // 場面の環境を設定 (空・太陽・もや)。前の場面の空は解放する
  setEnv(e) {
    Object.assign(this.env3, e); const E = this.env3, gl = this.gl;
    const l = Math.hypot(...E.sun); E.sun = E.sun.map((v) => v / l);
    for (const k in this.T) if (/^sky_/.test(k) && k !== E.sky) this.free(k);
    if (!image(E.sky)) return;
    const sky = this.tex(E.sky), p = this.pCube, u = p.u;
    gl.disable(gl.BLEND); gl.disable(gl.DEPTH_TEST); gl.disable(gl.CULL_FACE);
    const F = [[[1, 0, 0], [0, 0, -1], [0, -1, 0]], [[-1, 0, 0], [0, 0, 1], [0, -1, 0]], [[0, 1, 0], [1, 0, 0], [0, 0, 1]], [[0, -1, 0], [1, 0, 0], [0, 0, -1]], [[0, 0, 1], [1, 0, 0], [0, -1, 0]], [[0, 0, -1], [-1, 0, 0], [0, -1, 0]]];
    gl.bindFramebuffer(gl.FRAMEBUFFER, this.cubeF); this._fs(p); this._tex(0, sky); gl.viewport(0, 0, 64, 64);
    gl.uniform1i(u.uSky, 0); gl.uniform1f(u.uYaw, E.yaw); gl.uniform1f(u.uK, E.skyK); gl.uniform3fv(u.uSun, E.sun); gl.uniform3fv(u.uSunC, E.sunC); gl.uniform3fv(u.uUp, E.skyUp); gl.uniform3fv(u.uDn, E.skyDn); gl.uniform3fv(u.uHz, E.hz || [0, 0, 0]);
    for (let i = 0; i < 6; i++) {
      gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_CUBE_MAP_POSITIVE_X + i, this.cube, 0);
      gl.uniform3fv(u.uA, F[i][0]); gl.uniform3fv(u.uB, F[i][1]); gl.uniform3fv(u.uCx, F[i][2]); this._draw();
    }
    gl.bindTexture(gl.TEXTURE_CUBE_MAP, this.cube); gl.generateMipmap(gl.TEXTURE_CUBE_MAP); gl.texParameteri(gl.TEXTURE_CUBE_MAP, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
  }

  // ---------- フレーム ----------
  beginWorld() { this.n = 0; this.lineCount = 0; this.qn = 0; this.cq.length = 0; this.spr[0].n = this.spr[1].n = 0; this.spr[0].o.length = 0; this.lights.length = 0; this.planets.length = 0; this.tun = 0; this.phase = 'world'; this.draws = 0; }
  beginObjects() {}
  endObjects() {}
  overflow() { if (this.phase === 'hud') this.flush(); }
  beginHud() { this._scene(); this.phase = 'hud'; this.curTarget = null; const gl = this.gl; this._bind(this.targets.hud); gl.disable(gl.DEPTH_TEST); gl.clearColor(0, 0, 0, 1); gl.clear(gl.COLOR_BUFFER_BIT); }

  // ソリッドを積む。o: {glow:[r,g,b], flash, tint:[r,g,b], sx,sy,sz(非一様), cast, crack, fog}
  solid(S, x, y, z, yaw = 0, pitch = 0, roll = 0, s = 1, o = null) {
    if (!S) return;
    const c = this.cam, m = this.m, rad = S.r * s * (o && o.sx ? Math.max(o.sx, o.sy, o.sz) : 1);
    const vz = m[6] * (x - c.x) + m[7] * (y - c.y) + m[8] * (z - c.z);
    if (vz + rad < this.near || vz - rad > this.fogFar + 40) { if (!(o && o.far)) return; }
    const vx = m[0] * (x - c.x) + m[1] * (y - c.y) + m[2] * (z - c.z) + this.bendX * vz * vz, vy = m[3] * (x - c.x) + m[4] * (y - c.y) + m[5] * (z - c.z) + this.bendY * vz * vz;
    const lim = Math.max(vz, 0) * this.tanH; // 画面外は影だけ
    const off = Math.abs(vx) - rad * 1.3 > lim * this.aspect || Math.abs(vy) - rad * 1.3 > lim;
    let q = this.q[this.qn]; if (!q) q = this.q[this.qn] = { R: new Float32Array(9), N: new Float32Array(9), O: new Float32Array(3), tint: [1, 1, 1], glow: [1, 1, 1] };
    this.qn++;
    const N = this._objN(yaw, pitch, roll, q.N), R = q.R;
    const a = o && o.sx ? s * o.sx : s, b = o && o.sy ? s * o.sy : s, d = o && o.sz ? s * o.sz : s;
    for (let i = 0; i < 3; i++) { R[i] = N[i] * a; R[3 + i] = N[3 + i] * b; R[6 + i] = N[6 + i] * d; }
    q.O[0] = x; q.O[1] = y; q.O[2] = z; q.S = S; q.vz = vz; q.off = off; q.rad = rad;
    const t = o && o.tint, g = o && o.glow; q.tint[0] = t ? t[0] : 1; q.tint[1] = t ? t[1] : 1; q.tint[2] = t ? t[2] : 1; q.glow[0] = g ? g[0] : 1; q.glow[1] = g ? g[1] : 1; q.glow[2] = g ? g[2] : 1;
    q.flash = (o && o.flash) || 0; q.cast = !(o && o.cast === false); q.crack = (o && o.crack) || 0; q.fog = o && o.fog !== undefined ? o.fog : 1; q.dyn = null;
    return q;
  }
  // Ry(yaw)·Rx(pitch)·Rz(roll) (列優先)
  _objN(yaw, pitch, roll, N) {
    const cy = Math.cos(yaw), sy = Math.sin(yaw), cx = Math.cos(pitch), sx = Math.sin(pitch), cz = Math.cos(roll), sz = Math.sin(roll), p20 = sx * sz, p21 = sx * cz;
    N[0] = cy * cz + sy * p20; N[3] = -cy * sz + sy * p21; N[6] = sy * cx; N[1] = cx * sz; N[4] = cx * cz; N[7] = -sx; N[2] = -sy * cz + cy * p20; N[5] = sy * sz + cy * p21; N[8] = cy * cx;
    return N;
  }
  // コックピット (視点に固定。最前面の深度域に描く)
  cockpit(S, x, y, z = 0, yaw = 0, pitch = 0, roll = 0, s = 1, o = {}) { this.cq.push([S, x, y, z, yaw, pitch, roll, s, o]); }
  light(x, y, z, r, cr, cg, cb) { this.lights.push([x, y, z, r, cr, cg, cb, (cr + cg + cb) * r / (20 + Math.abs(z - this.cam.z))]); }
  // スプライト: k=0 爆炎 (fr=コマ 0..31、小数で補間) / k=1 発光 (fr=種類 0 光 1 フレア 2 輪 3 プラズマ)
  sprite(k, x, y, z, size, fr, rot, r, g, b, a, core = 0, sx = 1) {
    const B = this.spr[k]; if (B.n >= MAXS || a <= 0.003) return;
    const p = this._sp || (this._sp = [0, 0, 0]);
    this.toView(x, y, z, p); const vz = p[2]; if (vz < this.near + 0.2) return;
    const zz = vz * vz, kx = 1 / (vz * this.tanH), hx = (p[0] + this.bendX * zz) * kx / this.aspect, hy = (p[1] + this.bendY * zz) * kx, s = size * kx;
    if (Math.abs(hx) > 1 + s || Math.abs(hy) > 1 + s) return;
    const near = Math.min(1, (vz - this.near) / (size * 0.6 + 0.5)); a *= near; // 目の前では薄く
    const f = k === 0 ? Math.max(0, 1 - Math.max(0, vz - this.fogFar * 0.75) / (this.fogFar * 0.5)) : this._fog(vz) * 0.7 + 0.3; a *= f; if (a < 0.003) return;
    const c = Math.cos(rot) * s, d = Math.sin(rot) * s, ia = 1 / this.aspect, nz = this.dA + this.dB / Math.max(this.near, vz - size * (k === 0 ? 0.35 : 0.3));
    let u, v, w, h, u2, v2, mix = core;
    if (k === 0) { const i = Math.min(31, fr | 0), j = Math.min(31, i + 1); w = 1 / 8; h = 1 / 8; u = (i & 7) * w; v = (i >> 3) * h; u2 = (j & 7) * w; v2 = (j >> 3) * h; mix = fr - i; } else { w = h = 0.5; u = (fr & 1) * 0.5; v = (fr >> 1) * 0.5; u2 = u; v2 = v; }
    const e = 0.0015, V = B.v; let o = B.n * 4 * SF;
    for (let i = 0; i < 4; i++) {
      const X = i & 1 ? 1 : -1, Y = i & 2 ? 1 : -1, XX = X * sx; const fu = i & 1 ? w - e : e, fv = i & 2 ? e : h - e;
      V[o++] = hx + (XX * c - Y * d) * ia; V[o++] = hy + (XX * d + Y * c); V[o++] = nz; V[o++] = u + fu; V[o++] = v + fv; V[o++] = u2 + fu; V[o++] = v2 + fv; V[o++] = r; V[o++] = g; V[o++] = b; V[o++] = a; V[o++] = mix;
    }
    if (k === 0) B.o.push(vz);
    B.n++;
  }
  _vbo(S) {
    const gl = this.gl;
    if (S.gen !== this.gen) { S.vbo = gl.createBuffer(); S.gen = this.gen; gl.bindBuffer(gl.ARRAY_BUFFER, S.vbo); gl.bufferData(gl.ARRAY_BUFFER, S.data, S.dyn ? gl.DYNAMIC_DRAW : gl.STATIC_DRAW); S.dirty = false; } else gl.bindBuffer(gl.ARRAY_BUFFER, S.vbo);
    if (S.dirty) { gl.bufferSubData(gl.ARRAY_BUFFER, 0, new Uint8Array(S.data, 0, S.n * 32)); S.dirty = false; }
  }
  _attr(S) {
    const gl = this.gl; this._vbo(S);
    for (let i = 0; i < 5; i++) gl.enableVertexAttribArray(i);
    gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 32, 0); gl.vertexAttribPointer(1, 3, gl.BYTE, true, 32, 12); gl.vertexAttribPointer(2, 4, gl.BYTE, true, 32, 16); gl.vertexAttribPointer(3, 2, gl.FLOAT, false, 32, 20); gl.vertexAttribPointer(4, 4, gl.UNSIGNED_BYTE, true, 32, 28);
  }
  _attrOff(n = 5) { for (let i = 1; i < n; i++) this.gl.disableVertexAttribArray(i); }

  _scene() {
    const gl = this.gl, E = this.env3, T = this.targets, c = this.cam;
    if (!this.ready || !this.T[E.sky]) { for (const t of [T.scene, T.world]) { this._bind(t); gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT); } this.n = 0; return; } // 読み込み中
    const hc = Math.cos(this.head), hs = Math.sin(this.head);
    // 太陽の向き: 進路が曲がると空ごと回る
    const S = E.sun, sun = [S[0] * hc + S[2] * hs, S[1], -S[0] * hs + S[2] * hc];
    this.sunW = sun;
    const P = [1 / (this.tanH * this.aspect), 1 / this.tanH, this.dA, this.dB];
    // 影の座標系
    let sr = [sun[2], 0, -sun[0]]; let l = Math.hypot(sr[0], sr[2]) || 1; sr = [sr[0] / l, 0, sr[2] / l];
    const su = [sun[1] * sr[2], sun[2] * sr[0] - sun[0] * sr[2], -sun[1] * sr[0]], SE = [0.5 / E.shE, 0.5 / E.shZ, 0], SC = E.shC;
    gl.disable(gl.BLEND); gl.enable(gl.DEPTH_TEST); gl.depthFunc(gl.LEQUAL); gl.depthMask(true); gl.disable(gl.CULL_FACE);
    const useSh = this.shadows && E.shE > 0;
    if (useSh) {
      this._bind(T.shadow); gl.clearColor(1, 1, 1, 1); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
      const u = this.pDepth.u; gl.useProgram(this.pDepth.p); gl.uniform3fv(u.uSR, sr); gl.uniform3fv(u.uSU, su); gl.uniform3fv(u.uSL, sun); gl.uniform3fv(u.uSC, SC); gl.uniform3fv(u.uSE, SE);
      let last = null;
      for (let i = 0; i < this.qn; i++) {
        const q = this.q[i]; if (!q.cast) continue;
        const dx = q.O[0] - SC[0], dy = q.O[1] - SC[1], dz = q.O[2] - SC[2], r = q.rad + E.shE;
        if (Math.abs(dx * sr[0] + dz * sr[2]) > r || Math.abs(dx * su[0] + dy * su[1] + dz * su[2]) > r) continue;
        if (q.S !== last) { this._vbo(q.S); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 32, 0); last = q.S; }
        gl.uniformMatrix3fv(u.uR, false, q.R); gl.uniform3fv(u.uO, q.O); gl.drawArrays(gl.TRIANGLES, 0, q.S.n); this.draws++;
      }
    }
    // 本描画
    this._bind(T.scene); gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT); gl.depthRange(0.02, 1);
    const pr = this.pSolid[useSh ? 1 : 0], u = pr.u; gl.useProgram(pr.p);
    gl.uniform1i(u.uC, 0); gl.uniform1i(u.uN, 1); gl.uniform1i(u.uEnv, 2); gl.activeTexture(gl.TEXTURE2); gl.bindTexture(gl.TEXTURE_CUBE_MAP, this.cube);
    if (useSh) { gl.uniform1i(u.uSh, 3); this._tex(3, T.shadow); gl.uniform1f(u.uShT, 1.3 / SHN); }
    const setV = (V, cam, bx, by, PP) => { gl.uniformMatrix3fv(u.uV, false, V); gl.uniform3fv(u.uCam, cam); gl.uniform2f(u.uBend, bx, by); gl.uniform4fv(u.uP, PP); };
    const m = this.m, Vm = new Float32Array([m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]]);
    setV(Vm, [c.x, c.y, c.z], this.bendX, this.bendY, P);
    gl.uniform3fv(u.uSR, sr); gl.uniform3fv(u.uSU, su); gl.uniform3fv(u.uSL, sun); gl.uniform3fv(u.uSC, SC); gl.uniform3fv(u.uSE, SE);
    gl.uniform3fv(u.uSun, sun); gl.uniform3fv(u.uSunC, E.sunC); gl.uniform3fv(u.uAmbU, E.up); gl.uniform3fv(u.uAmbD, E.dn); gl.uniform3fv(u.uFogC, E.fogC); gl.uniform2f(u.uHead, hc, hs);
    const L = this.lights.sort((a, b) => b[7] - a[7]), lp = new Float32Array(16), lc = new Float32Array(12);
    for (let i = 0; i < 4; i++) { const q = L[i]; if (q) { lp.set([q[0], q[1], q[2], 1 / (q[3] * q[3])], i * 4); lc.set([q[4], q[5], q[6]], i * 3); } else lp[i * 4 + 3] = 1e6; }
    gl.uniform4fv(u['uLp[0]'], lp); gl.uniform3fv(u['uLc[0]'], lc);
    const fogR = 1 / Math.max(1, this.fogFar - this.fogNear); let lastF = -1;
    const drawQ = (q, mat) => {
      if (q.S !== this._ls) { this._attr(q.S); this._ls = q.S; }
      gl.uniformMatrix3fv(u.uR, false, q.R); gl.uniformMatrix3fv(u.uRN, false, q.N); gl.uniform3fv(u.uO, q.O); gl.uniform3fv(u.uTint, q.tint); gl.uniform3fv(u.uGlow, q.glow); gl.uniform2f(u.uFl, q.flash, 1); gl.uniform1f(u.uCrack, q.crack);
      if (q.fog !== lastF) { lastF = q.fog; gl.uniform4f(u.uFog, this.fogNear, q.fog ? fogR : 0, E.fogK, this.fogMax * q.fog); }
      for (const g of q.S.groups) if (g.mat === mat) { gl.drawArrays(gl.TRIANGLES, g.start, g.count); this.draws++; }
    };
    // コックピット (最前面、曲がり・もや無し、視野角固定)
    this._ls = null;
    const mats = Object.keys(MATS), vis = this.q.slice(0, this.qn).filter((q) => !q.off).sort((a, b) => a.vz - b.vz);
    if (this.cq.length) {
      gl.depthRange(0, 0.02); const t0 = Math.tan(0.46); setV(Vm, [0, 0, 0], 0, 0, [1 / (t0 * this.aspect), 1 / t0, this.dA, this.dB]);
      gl.uniform3f(u.uSC, 1e6, 0, 0); // 影は受けない
      // 視点座標のモデルを世界座標へ (R = V^T) → 光は世界の向きのまま当たる
      for (const [S0, x, y, z, yaw, pitch, roll, sc, o] of this.cq) {
        const q = this._cq || (this._cq = { R: new Float32Array(9), N: new Float32Array(9), O: new Float32Array(3) }), M = this._objN(yaw, pitch, roll, q.V || (q.V = new Float32Array(9)));
        for (let i = 0; i < 3; i++) { for (let k = 0; k < 3; k++) q.N[k * 3 + i] = m[i] * M[k * 3] + m[3 + i] * M[k * 3 + 1] + m[6 + i] * M[k * 3 + 2]; q.O[i] = m[i] * x + m[3 + i] * y + m[6 + i] * z; }
        for (let i = 0; i < 9; i++) q.R[i] = q.N[i] * sc;
        q.S = S0; q.tint = o.tint || [1, 1, 1]; q.glow = o.glow || [1, 1, 1]; q.flash = o.flash || 0; q.crack = 0; q.fog = 0;
        for (const mt of mats) if (S0.groups.some((g) => g.mat === mt)) { this._setMat(u, mt); drawQ(q, mt); }
      }
      gl.depthRange(0.02, 1); setV(Vm, [c.x, c.y, c.z], this.bendX, this.bendY, P); gl.uniform3fv(u.uSC, SC); this._ls = null; lastF = -1;
    }
    for (const mt of mats) { let set = false; for (const q of vis) { if (!q.S.groups.some((g) => g.mat === mt)) continue; if (!set) { this._setMat(u, mt); set = true; } drawQ(q, mt); } }
    this._attrOff();
    // 空・惑星・トンネル
    this._drawSky(Vm, P, sun, hc, hs);
    // 爆炎 (奥から)
    if (this.spr[0].n) { const B = this.spr[0], ord = B.o.map((z, i) => [z, i]).sort((a, b) => b[0] - a[0]); this._sprites(this.pFire, this.tex('fire'), B, ord, true); }
    gl.depthRange(0, 1);
    // 発光レイヤー
    this._bind(T.world); gl.clearColor(0, 0, 0, 1); gl.clear(gl.COLOR_BUFFER_BIT); gl.depthRange(0.02, 1); gl.enable(gl.DEPTH_TEST); gl.depthMask(false);
    super.flush();
    if (this.spr[1].n) this._sprites(this.pAdd, this.tex('spr'), this.spr[1], null, false);
    gl.depthMask(true); gl.disable(gl.DEPTH_TEST); gl.depthRange(0, 1);
  }
  _setMat(u, mt) { const M = MATS[mt], gl = this.gl; this._tex(0, this.T[mt + '_c']); this._tex(1, this.targets['n_' + mt]); gl.uniform4f(u.uMat, M.n, M.g, M.m, M.e); }
  _drawSky(Vm, P, sun, hc, hs) {
    const gl = this.gl, E = this.env3; gl.depthMask(false);
    const head = (u) => { gl.uniformMatrix3fv(u.uV, false, Vm); gl.uniform4fv(u.uP, P); gl.uniform2f(u.uHead, hc, hs); };
    if (this.tun < 0.995) {
      const u = this.pSky.u; gl.useProgram(this.pSky.p); head(u); this._tex(0, this.tex(E.sky)); gl.uniform1i(u.uSky, 0); gl.uniform1f(u.uYaw, E.yaw); gl.uniform1f(u.uK, E.skyK); gl.uniform3fv(u.uSun, E.sun); gl.uniform3fv(u.uSunC, E.sunC); gl.uniform3fv(u.uUp, E.skyUp); gl.uniform3fv(u.uDn, E.skyDn); gl.uniform3fv(u.uHz, E.hz || [0, 0, 0]);
      gl.bindBuffer(gl.ARRAY_BUFFER, this.skyV); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.skyI); gl.enableVertexAttribArray(0); gl.enableVertexAttribArray(1); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 20, 0); gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 20, 12);
      gl.drawElements(gl.TRIANGLES, this.skyN, gl.UNSIGNED_SHORT, 0);
      for (const p of this.planets) {
        // 傾き: 自転軸 (rx, rz) と自転 (spin)
        const cs = Math.cos(p.spin || 0), sn = Math.sin(p.spin || 0), cx = Math.cos(p.rx || 0), sx = Math.sin(p.rx || 0), cz = Math.cos(p.rz || 0), sz = Math.sin(p.rz || 0);
        const mul = (a, b) => { const o = []; for (let i = 0; i < 3; i++) for (let j = 0; j < 3; j++) o.push(a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j]); return o; };
        const tilt = mul([cz, -sz, 0, sz, cz, 0, 0, 0, 1], [1, 0, 0, 0, cx, -sx, 0, sx, cx]), R = mul(tilt, [cs, 0, sn, 0, 1, 0, -sn, 0, cs]), tr = (a) => new Float32Array([a[0], a[3], a[6], a[1], a[4], a[7], a[2], a[5], a[8]]);
        const pa = this.head + (p.yaw || 0), ph = [Math.cos(pa), Math.sin(pa)], yc = Math.cos(p.yaw || 0), ys = Math.sin(p.yaw || 0), psun = [E.sun[0] * yc - E.sun[2] * ys, E.sun[1], E.sun[0] * ys + E.sun[2] * yc];
        const w = this.pPlanet.u; gl.useProgram(this.pPlanet.p); head(w); gl.uniform2f(w.uHead, ph[0], ph[1]); gl.enable(gl.CULL_FACE); gl.cullFace(gl.FRONT);
        gl.uniformMatrix3fv(w.uR, false, tr(R)); gl.uniform3f(w.uO, p.x, p.y, p.r); gl.uniform1i(w.uC, 0); gl.uniform1i(w.uN, 1); this._tex(0, this.tex(p.tex)); this._tex(1, this.tex(p.ntex || p.tex));
        gl.uniform3fv(w.uSun, psun); gl.uniform3fv(w.uSunC, E.sunC); gl.uniform3fv(w.uAtm, p.atm); gl.uniform4f(w.uOp, p.op[0], p.op[1], p.op[2], 0);
        gl.bindBuffer(gl.ARRAY_BUFFER, this.skyV); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 20, 0); gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 20, 12);
        const back = () => { const g = this.pRing.u; gl.useProgram(this.pRing.p); head(g); gl.uniform2f(g.uHead, ph[0], ph[1]); gl.disable(gl.CULL_FACE); gl.enable(gl.BLEND); gl.blendFuncSeparate(gl.ONE, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE); gl.uniformMatrix3fv(g.uR, false, tr(tilt)); gl.uniform3f(g.uO, p.x, p.y, p.r); gl.uniform1i(g.uC, 0); this._tex(0, this.tex('ring')); gl.uniform3fv(g.uSun, psun); gl.uniform3fv(g.uSunC, E.sunC); gl.uniform3f(g.uNr, tilt[1], tilt[4], tilt[7]); gl.bindBuffer(gl.ARRAY_BUFFER, this.ringV); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 20, 0); gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 20, 12); gl.drawArrays(gl.TRIANGLE_STRIP, 0, this.ringN); gl.disable(gl.BLEND); };
        gl.depthMask(!!p.ring); gl.drawElements(gl.TRIANGLES, this.skyN, gl.UNSIGNED_SHORT, 0); gl.depthMask(false); gl.disable(gl.CULL_FACE);
        if (p.ring) back();
      }
      gl.disableVertexAttribArray(1);
    }
    if (this.tun > 0.005) {
      if (!this.tunS) this.tunS = this._tunnel(); const u = this.pTunnel.u, S = this.tunS; gl.useProgram(this.pTunnel.p); this._attr(S);
      gl.uniformMatrix3fv(u.uV, false, Vm); gl.uniform4fv(u.uP, P); gl.uniform2f(u.uBend, this.bendX * 0.55, this.bendY * 0.55); gl.uniform3f(u.uCam, this.cam.x * 0.5, this.cam.y * 0.5, 0); gl.uniformMatrix3fv(u.uR, false, I3); gl.uniform3f(u.uO, 0, 0, 0);
      if (u.uRN) gl.uniformMatrix3fv(u.uRN, false, I3);
      this._tex(0, this.tex('warp')); gl.uniform1i(u.uT, 0); gl.uniform4f(u.uK, this.tunP[0] % 1, this.tunP[1] % 1, this.tun, 0); gl.uniform3f(u.uA, 0.16, 0.42, 1.0); gl.uniform3f(u.uB, 0.62, 0.22, 1.0);
      gl.enable(gl.DEPTH_TEST); gl.depthFunc(gl.LESS); gl.depthMask(true); gl.depthRange(0.9996, 1);   // 曲がった先の壁が重なって白く光らないよう、手前の壁だけを残す
      gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE); gl.drawArrays(gl.TRIANGLES, 0, S.n); gl.disable(gl.BLEND); gl.depthRange(0, 1); gl.depthFunc(gl.LEQUAL); this._attrOff();
    }
    gl.depthMask(true);
  }
  _tunnel() { // 半径 90 の筒 (z -20〜1000)。UV: u=周 v=奥行き/500
    const N = 40, M = 14, v = []; const zs = []; for (let i = 0; i <= M; i++) zs.push(-20 + 1020 * Math.pow(i / M, 1.6));
    for (let k = 0; k < M; k++) for (let i = 0; i < N; i++) for (const [a, b] of [[0, 0], [1, 0], [1, 1], [0, 0], [1, 1], [0, 1]]) { const t = (i + a) / N * Math.PI * 2, z = zs[k + b]; const q = z > 560 ? Math.sqrt(Math.max(0, 1 - ((z - 560) / 440) ** 2)) : 1; v.push([Math.cos(t) * 95 * q, Math.sin(t) * 70 * q, z, (i + a) / N, z / 500]); }
    const B = new ArrayBuffer(v.length * 32), F = new Float32Array(B); v.forEach((p, i) => { F[i * 8] = p[0]; F[i * 8 + 1] = p[1]; F[i * 8 + 2] = p[2]; F[i * 8 + 5] = p[3]; F[i * 8 + 6] = p[4]; });
    return { data: B, n: v.length, groups: [], r: 1000, gen: -1 };
  }
  _sprites(prg, tex, B, order, alpha) {
    const gl = this.gl; let V = B.v;
    if (order) { const W = this._sv || (this._sv = new Float32Array(MAXS * 4 * SF)); order.forEach(([, i], k) => W.set(V.subarray(i * 4 * SF, (i + 1) * 4 * SF), k * 4 * SF)); V = W; }
    gl.useProgram(prg.p); gl.bindBuffer(gl.ARRAY_BUFFER, this.sbo); gl.bufferSubData(gl.ARRAY_BUFFER, 0, V.subarray(0, B.n * 4 * SF)); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.ibo);
    for (let i = 0; i < 4; i++) gl.enableVertexAttribArray(i); const st = SF * 4;
    gl.vertexAttribPointer(0, 3, gl.FLOAT, false, st, 0); gl.vertexAttribPointer(1, 4, gl.FLOAT, false, st, 12); gl.vertexAttribPointer(2, 4, gl.FLOAT, false, st, 28); gl.vertexAttribPointer(3, 1, gl.FLOAT, false, st, 44);
    this._tex(0, tex); gl.uniform1i(prg.u.uT, 0); gl.enable(gl.DEPTH_TEST); gl.depthMask(false); gl.enable(gl.BLEND);
    if (alpha) gl.blendFuncSeparate(gl.ONE, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE_MINUS_SRC_ALPHA); else gl.blendFunc(gl.ONE, gl.ONE);
    gl.drawElements(gl.TRIANGLES, B.n * 6, gl.UNSIGNED_SHORT, 0); gl.disable(gl.BLEND); gl.depthMask(true); this._attrOff(4);
  }

  present(dt) {
    this.flush();
    const gl = this.gl, T = this.targets, fx = this.fx, E = this.env3; gl.disable(gl.BLEND); gl.disable(gl.DEPTH_TEST);
    const prev = T['trail' + this.trailIdx], next = T['trail' + (1 - this.trailIdx)];
    this._bind(next); this._fs(this.pTrail3); let u = this.pTrail3.u; this._tex(0, T.world); this._tex(1, prev); gl.uniform1i(u.uW, 0); gl.uniform1i(u.uPrev, 1); gl.uniform1f(u.uDecay, Math.pow(fx.decay * 0.9, dt * 60)); this._draw(); this.trailIdx = 1 - this.trailIdx;
    const { b0a, b0b, b1a, b1b, b2a, b2b } = T;
    this._bind(b0a); this._fs(this.pPre3); u = this.pPre3.u; this._tex(0, T.scene); this._tex(1, next); this._tex(2, T.hud); gl.uniform1i(u.uS, 0); gl.uniform1i(u.uT, 1); gl.uniform1i(u.uH, 2); gl.uniform2f(u.uTx, 0.5 / b0a.w, 0.5 / b0a.h); gl.uniform1f(u.uDim, fx.dim); this._draw();
    this._blur(b0a, b0b, 1.0); this._down(b0a, b1a); this._blur(b1a, b1b, 1.1); this._down(b1a, b2a); this._blur(b2a, b2b, 1.3);
    this._bind(null); this._fs(this.pFinal3); u = this.pFinal3.u;
    [T.scene, next, T.hud, b0a, b1a, b2a].forEach((t, i) => this._tex(i, t)); ['uS', 'uT', 'uH', 'uB0', 'uB1', 'uB2'].forEach((n, i) => gl.uniform1i(u[n], i));
    gl.uniform4f(u.uFlash, fx.flash[0], fx.flash[1], fx.flash[2], fx.flash[3]); gl.uniform3fv(u.uTint, fx.tint); gl.uniform3fv(u.uSh, E.grade[0]); gl.uniform3fv(u.uHi, E.grade[1]); gl.uniform1f(u.uSat, E.grade[2]);
    gl.uniform2f(u.uTx, 1 / this.W, 1 / this.H); gl.uniform1f(u.uAber, fx.aber); gl.uniform1f(u.uGlitch, fx.glitch); gl.uniform1f(u.uTime, fx.time); gl.uniform1f(u.uVig, fx.vig); gl.uniform1f(u.uBloom, fx.bloom * 0.62); gl.uniform1f(u.uDim, fx.dim); gl.uniform1f(u.uBlur, fx.blur); gl.uniform1f(u.uRes, this.canvas.height);
    this._draw();
  }
}

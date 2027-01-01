"""ENDURANCE SIX の 45 秒の PV をつなぐ: python3 tools/pv-endurance.py <場面の入ったフォルダ> <出力する mp4>

場面は android で
  GALLIVM_PERF=nopt gradle :endurance:testReleaseUnitTest --tests '*Pv0Test*' --tests '*Pv1Test*' --tests '*Pv2Test*' -PpvDir=<フォルダ> -ProbolectricDir=<dir>
として作る (seg0〜13 の .mp4 と .pcm、チームごとの全開の音 car0〜5.pcm)。ffmpeg と numpy が必要。
チーム紹介 (1〜6) と車を選ぶ画面 (8) には、その車の全開の音を重ねる。GALLIVM_PERF=nopt は、計算機によっては PC のソフト描画が落ちるのを避けるため。
"""
import json, subprocess, sys
import numpy as np
D, O = sys.argv[1], sys.argv[2]; SR = 44100; N = 14
def run(*a): return subprocess.run(a, check=True, capture_output=True, text=True)
def frames(f): return int(run('ffprobe','-v','error','-count_packets','-select_streams','v:0','-show_entries','stream=nb_read_packets','-of','csv=p=0',f).stdout.strip().strip(','))
def load(n): a = np.fromfile(f'{D}/{n}.pcm', '<i2').astype(float); return a[:len(a) // 2 * 2].reshape(-1, 2)
def env(n, i=0.05, o=0.12): e = np.ones(n); a = int(i * SR); b = int(o * SR); e[:a] = np.linspace(0, 1, a); e[n - b:] *= np.linspace(1, 0, b); return e[:, None]
def put(x, y, at, gain, i=0.05, o=0.12): k = int(at * SR); y = y[:len(x) - k]; x[k:k + len(y)] += y * env(len(y), i, o) * gain
cars = [load(f'car{k}') for k in range(6)]; cars = [c * (7600 / np.sqrt((c ** 2).mean())) for c in cars]   # 車ごとの大きさをそろえる
out = []; total = 0
for i in range(N):
    n = frames(f'{D}/seg{i}.mp4'); w = n * SR // 60; a = load(f'seg{i}')[:w]; x = np.zeros((w, 2)); x[:len(a)] = a; total += n
    if 1 <= i <= 6: x *= 0.25; put(x, cars[i - 1][:w], 0, 1.0)
    if i == 8:
        for at, k in ((0.0, 0), (0.7, 1), (1.7, 2), (2.7, 5)): put(x, cars[k][:int(1.25 * SR)], at + 0.03, 0.75, 0.04, 0.35)
    print(i, n, 'コマ', round(n / 60, 2), '秒  音の大きさ', int(np.sqrt((x ** 2).mean()))); out.append(x)
np.clip(np.concatenate(out), -32767, 32767).astype('<i2').tofile(D + '/all.pcm'); print('長さ', total / 60, '秒')
open(D + '/list.txt', 'w').write(''.join(f"file 'seg{i}.mp4'\n" for i in range(N)))
AF = 'loudnorm=I=-16:TP=-1.5:LRA=11'; raw = ['-f','s16le','-ar',str(SR),'-ac','2','-i',D + '/all.pcm']
r = subprocess.run(['ffmpeg','-hide_banner','-nostats',*raw,'-af',AF + ':print_format=json','-f','null','-'], capture_output=True, text=True).stderr; m = json.loads(r[r.rindex('{'):r.rindex('}') + 1])
AF += f":measured_I={m['input_i']}:measured_TP={m['input_tp']}:measured_LRA={m['input_lra']}:measured_thresh={m['input_thresh']}:offset={m['target_offset']}:linear=true"
run('ffmpeg','-y','-v','error','-f','concat','-i',D + '/list.txt',*raw,'-c:v','libx264','-preset','medium','-crf','22','-maxrate','9000k','-bufsize','12000k','-profile:v','high','-pix_fmt','yuv420p','-colorspace','bt709','-color_primaries','bt709','-color_trc','bt709','-vf','scale=in_color_matrix=bt601:out_color_matrix=bt709:in_range=tv:out_range=tv','-af',AF,'-c:a','aac','-b:a','192k','-ar','44100','-movflags','+faststart',O)

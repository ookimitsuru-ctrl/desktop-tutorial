"""各視点の PV をつなぐ: python3 tools/pv-join.py <場面の入ったフォルダ> <出力先> [まとめた動画の名前]

場面は android で
  gradle :app:testDebugUnitTest --tests '*Pv0Test*' --tests '*Pv1Test*' --tests '*Pv2Test*' -PpvDir=<フォルダ> -PtestHeap=1400m -ProbolectricDir=<dir>
として作る (seg0〜7 の .mp4 と .pcm)。1 本にまとめた FormulaSimulator-PV.mp4 と、視点ごとの view-*.mp4 を書き出す。
名前を付けたとき (例: 45 秒版の場面は -PpvLen=45 で作り、FormulaSimulator-PV-45s.mp4 とする) は、まとめた 1 本だけを書き出す。ffmpeg が必要。
"""
import subprocess, sys, os, json
D, O = sys.argv[1], sys.argv[2]; NAME = sys.argv[3] if len(sys.argv) > 3 else ''; os.makedirs(O,exist_ok=True); SR=44100
def run(*a): return subprocess.run(a,check=True,capture_output=True,text=True)
def frames(f): return int(run('ffprobe','-v','error','-count_packets','-select_streams','v:0','-show_entries','stream=nb_read_packets','-of','csv=p=0',f).stdout.strip().strip(','))
pcm=b''; lens=[]
for i in range(8):
    n=frames(f'{D}/seg{i}.mp4'); want=n*SR//60*4; b=open(f'{D}/seg{i}.pcm','rb').read(); print(i,n,'コマ',round(n/60,2),'秒 音',round(len(b)/4/SR,2)); b=(b+bytes(max(0,want-len(b))))[:want]; open(f'{D}/a{i}.pcm','wb').write(b); pcm+=b; lens.append(n)
open(D+'/all.pcm','wb').write(pcm); open(D+'/list.txt','w').write(''.join(f"file 'seg{i}.mp4'\n" for i in range(8)))
AF='loudnorm=I=-16:TP=-1.5:LRA=11'; raw=['-f','s16le','-ar',str(SR),'-ac','2']
r=subprocess.run(['ffmpeg','-hide_banner','-nostats',*raw,'-i',D+'/all.pcm','-af',AF+':print_format=json','-f','null','-'],capture_output=True,text=True).stderr
m=json.loads(r[r.rindex('{'):r.rindex('}')+1]); print('元の音量',m['input_i'],'LUFS ピーク',m['input_tp'])
AF2=f"{AF}:measured_I={m['input_i']}:measured_TP={m['input_tp']}:measured_LRA={m['input_lra']}:measured_thresh={m['input_thresh']}:offset={m['target_offset']}:linear=true"
V=['-c:v','libx264','-preset','slow','-profile:v','high','-pix_fmt','yuv420p','-colorspace','bt709','-color_primaries','bt709','-color_trc','bt709','-vf','scale=in_color_matrix=bt601:out_color_matrix=bt709:in_range=tv:out_range=tv']
A=['-c:a','aac','-b:a','192k','-ar','44100','-movflags','+faststart']
B=['-b:v','3800k','-maxrate','7000k','-bufsize','9000k','-passlogfile',D+'/p']
run('ffmpeg','-y','-v','error','-f','concat','-i',D+'/list.txt',*V,*B,'-pass','1','-an','-f','null','/dev/null')
run('ffmpeg','-y','-v','error','-f','concat','-i',D+'/list.txt',*raw,'-i',D+'/all.pcm',*V,*B,'-pass','2','-af',AF2,*A,O+'/'+(NAME or 'FormulaSimulator-PV.mp4'))
if NAME: sys.exit()
names=['','1-naname-ue','2-oikake','3-shasai','4-maue-shinko-ue','5-maue-shinko-migi','6-maue-kita-ue']
for i in range(1,7): run('ffmpeg','-y','-v','error','-i',f'{D}/seg{i}.mp4',*raw,'-i',f'{D}/a{i}.pcm','-crf','24',*V,'-af',AF2,*A,f'{O}/view-{names[i]}.mp4')

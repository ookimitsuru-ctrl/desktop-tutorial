# おうちAI — 自宅の Mac の LLM と音声で会話する

スマホ (iPhone / Android) のブラウザで話しかけると、自宅の Mac の LLM が音声で返事をします。
音声認識、LLM、音声合成はすべて Mac の中で動きます。

```
スマホ ──Tailscale (https)──▶ Mac: server.py ─▶ Whisper ─▶ LLM (Ollama) ─▶ VOICEVOX / say
```

## Mac の準備

1. [uv](https://docs.astral.sh/uv/) を入れる: `brew install uv`
2. [Ollama](https://ollama.com/) を入れて、モデルを取得する: `ollama pull gemma3:4b`
3. (おすすめ) [VOICEVOX](https://voicevox.hiroshiba.jp/) を入れて起動しておく。
   起動していなければ、macOS 標準の読み上げ (`say` の Kyoko) を使います。
4. サーバーを起動する: `uv run server.py`
   初回は Whisper のモデル (約 500MB) をダウンロードします。
5. Mac のブラウザで http://127.0.0.1:8000 を開き、会話できるか確かめる。

## スマホからつなぐ

1. Mac とスマホに [Tailscale](https://tailscale.com/) を入れ、同じアカウントでログインする。
2. Mac で `tailscale serve --bg 8000` を実行する。
   初めてのときは、HTTPS を有効にするためのリンクが表示されます。
3. 表示された `https://….ts.net` をスマホで開き、マイクを許可する。
4. ブラウザのメニューから「ホーム画面に追加」する。

マイクは https でないと使えないため、`http://` と IP アドレスの組み合わせでは動きません。
アプリにログイン機能はなく、自分の Tailscale ネットワークに入れる人だけが使える前提です。
インターネット全体に公開する `tailscale funnel` は使わないでください。

外出中は Mac がスリープしないように、`caffeinate -s uv run server.py` で起動します (電源接続時に有効)。

## 設定 (環境変数)

| 名前 | 初期値 | 説明 |
|---|---|---|
| `LLM_MODEL` | `gemma3:4b` | 使うモデル名 |
| `LLM_URL` | `http://127.0.0.1:11434/v1` | LM Studio なら `http://127.0.0.1:1234/v1` |
| `WHISPER_MODEL` | `small` | 聞き間違いが多ければ `large-v3-turbo` (遅くなります) |
| `VOICEVOX_SPEAKER` | `3` | 声の番号。一覧は http://127.0.0.1:50021/speakers |
| `SAY_VOICE` | `Kyoko` | VOICEVOX がないときの声 |
| `SYSTEM_PROMPT` | (server.py を参照) | 性格や話し方の指示 |
| `PORT` | `8000` | 待ち受けポート |

例: `LLM_MODEL=gemma3:12b WHISPER_MODEL=large-v3-turbo uv run server.py`

VOICEVOX の音声を公開・配布するときは、キャラクターごとの利用規約とクレジット表記を確認してください。

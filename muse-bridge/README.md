# muse-bridge

Muse(Meta のエージェントアプリ)から、Mac のローカル LLM を道具として呼び出すための小さな MCP サーバー。

```
Muse → HTTPS(Tailscale Funnel など) → このサーバー :8765 → ローカル LLM :8000
```

## 必要なもの

- [uv](https://docs.astral.sh/uv/)
- OpenAI 互換の API を持つローカル LLM(既定は `http://127.0.0.1:8000/v1`)
- HTTPS のトンネル(下の例は [Tailscale Funnel](https://tailscale.com/kb/1223/funnel))

## 手順(Mac 上で実行)

1. LLM が応答することを確認する。

   ```bash
   curl -s http://127.0.0.1:8000/v1/models
   ```

2. このリポジトリを取得する。

   ```bash
   git clone -b claude/gallant-bardeen-zk00bp https://github.com/ookimitsuru-ctrl/desktop-tutorial.git ~/muse-bridge-repo
   ```

3. トンネルを開き、表示された `https://<名前>.ts.net` を控える。

   ```bash
   tailscale funnel --bg 8765
   ```

4. サーバーを起動する。`<名前>.ts.net` は手順 3 のホスト名(`https://` は付けない)。

   ```bash
   MUSE_BRIDGE_HOSTS=<名前>.ts.net ~/muse-bridge-repo/muse-bridge/start.sh
   ```

5. 合言葉をクリップボードにコピーする。

   ```bash
   pbcopy < ~/.muse-bridge/token
   ```

6. Muse のチャットでカスタムコネクタの追加を頼む。URL は `https://<名前>.ts.net/mcp`、認証は Bearer トークン。合言葉はチャット本文に貼らず、コネクタの入力欄にだけ貼る。
7. Muse に「ask_local_llm で自己紹介させて」と頼んで確認する。

手順 6 の Muse 側の操作は、第三者の説明をもとにしていて、Meta の公式文書では確認していません。

## 設定(環境変数)

| 名前 | 既定値 | 内容 |
|---|---|---|
| `MUSE_BRIDGE_HOSTS` | なし | 公開ホスト名(カンマ区切り)。無いとトンネル経由は 421 になる |
| `MUSE_BRIDGE_PORT` | `8765` | 待ち受けポート |
| `LLM_BASE_URL` | `http://127.0.0.1:8000/v1` | ローカル LLM |
| `LLM_MODEL` | 一覧の先頭 | 使うモデル |
| `LLM_API_KEY` | なし | LLM 側で鍵が必要な場合 |

## 止め方

公開をやめる:

```bash
tailscale funnel --https=443 off
```

サーバーは起動した画面で `Ctrl+C`。合言葉を作り直すには `~/.muse-bridge/token` を消して起動し直し、Muse 側も更新します。

## 注意

- トンネルを開いている間、この入口はインターネットから届きます。合言葉を知っている人はあなたの LLM を使えます。
- LLM の回答は Muse を通じて Meta のクラウドに送られます。

# ローカル推論スタック: Hermes Agent + Splash + Qwen4-35B-A3B (8bit)

Mac (Apple silicon) 上で、ローカルの LLM を推論エンジン Splash で動かし、そのエンドポイントに Hermes Agent を接続する構成のメモです。

## 構成

```
Hermes Agent ──(OpenAI / Anthropic 互換 API)──▶ splash serve ──▶ Qwen4-35B-A3B (MLX 8bit)
                                            http://127.0.0.1:8000
```

| コンポーネント | 役割 |
| --- | --- |
| Hermes Agent | Nous Research のエージェント。ツール実行や対話を担当 |
| Splash | Inco AI の Apple silicon 向けローカル推論エンジン |
| Qwen4-35B-A3B | Alibaba の MoE モデル（総 35B、有効パラメータ約 3B、ネイティブ 1M トークン文脈、マルチモーダル） |

## 動作要件

- Apple M3 以降、macOS 26.4 以降（デスクトップアプリの要件。CLI の要件は未確認）
- Qwen4 は 24GB 以上のメモリで動作するとリリースノートに記載
- 8bit は 4bit より重いため、メモリには余裕を見てください（目安は未確認）

## セットアップ

### 1. Splash のインストール

```bash
brew install incoai/tap/splash
# 更新: brew update && brew upgrade splash
```

### 2. 推論サーバーの起動（8bit）

Splash の MLX 形式は 2/3/4/5/6/8bit の量子化に対応しています。8bit の Qwen4-35B-A3B は、リリースノートに「検証済みのサードパーティ製 8bit チェックポイント（vision 付き）」とありますが、リポジトリ名は確認できていません。Hugging Face で 8bit 版の MLX モデルを探し、そのリポジトリ ID を指定してください。

```bash
splash serve --model <8bit の MLX リポジトリ ID>
# 参考: 公式に記載のある 4bit
# splash serve --model mlx-community/Qwen4-35B-A3B-4bit
```

- `Ready` と表示されるまで待ちます。
- 既定ポートは 8000 と推定されます（README が `http://127.0.0.1:8000` を案内）。別ポートにする場合は `--port` を使い、エージェント側にも同じ値を渡します。
- チャット API は `POST http://127.0.0.1:8000/v1/chat/completions`。
- README によると、OpenAI の Chat Completions / Responses / Completions と Anthropic Messages に対応します。

### 3. Hermes Agent の起動

別のターミナルで、サーバー起動中に実行します。

```bash
splash hermes
```

`splash hermes` が Hermes にどのような設定を書き込むかは、確認できた範囲では記載がありません。うまく接続できない場合は、Splash の docs/ の設定ページを確認し、Hermes 側で OpenAI 互換のベース URL に `http://127.0.0.1:8000/v1` を指定してください。

## 未検証・不明点

- 8bit の Qwen4-35B-A3B の正確なリポジトリ名と必要メモリ量
- `splash hermes` の設定内容
- CLI の最小システム要件
- 手順は公開情報をもとにまとめたもので、実機では検証していません。

## 参考

- Splash: https://github.com/incoai/splash （リリース: https://github.com/incoai/splash/releases）
- Splash 紹介: https://inco.ai/blog/splash/
- Qwen4-35B-A3B: https://www.marktechpost.com/2026/12/04/alibaba-qwen4-35b-a3b-open-weight-moe-1m-context/

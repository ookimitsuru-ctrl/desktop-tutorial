#!/bin/sh
# 合言葉(初回だけ自動生成)を読み込んでサーバーを起動する。
set -eu
dir="$HOME/.muse-bridge"
if [ ! -s "$dir/token" ]; then
  umask 077
  mkdir -p "$dir"
  python3 -c 'import secrets; print(secrets.token_urlsafe(32))' > "$dir/token"
  echo "合言葉を作りました: $dir/token"
fi
MUSE_BRIDGE_TOKEN="$(cat "$dir/token")"
export MUSE_BRIDGE_TOKEN
exec uv run "$(dirname "$0")/server.py"

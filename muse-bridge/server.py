# /// script
# requires-python = ">=3.10"
# dependencies = ["mcp==2.4.1", "httpx2", "uvicorn"]
# ///
"""Muse から Mac 上のローカル LLM を呼ぶための MCP サーバー。

公開するツールは ask_local_llm だけ。127.0.0.1 だけで待ち受けるので、
外からはトンネル経由でのみ届く。Bearer トークンが無いリクエストは 401。
"""

import asyncio
import hmac
import os
import sys

import httpx2
import uvicorn
from mcp.server import MCPServer
from mcp.server.transport_security import TransportSecuritySettings

LLM_BASE_URL = os.environ.get("LLM_BASE_URL", "http://127.0.0.1:8000/v1").rstrip("/")
LLM_MODEL = os.environ.get("LLM_MODEL", "")  # 空なら /models の先頭を使う
LLM_API_KEY = os.environ.get("LLM_API_KEY", "")
PORT = int(os.environ.get("MUSE_BRIDGE_PORT", "8765"))
TOKEN = os.environ.get("MUSE_BRIDGE_TOKEN", "")
HOSTS = [h.strip() for h in os.environ.get("MUSE_BRIDGE_HOSTS", "").split(",") if h.strip()]
MAX_PROMPT_CHARS = 100_000
MAX_TOKENS = 32768

mcp = MCPServer("mac-local-llm")
slot = asyncio.Semaphore(1)  # 他の用途と共有する LLM を占有しないよう、同時に 1 件


@mcp.tool()
async def ask_local_llm(prompt: str, system: str = "", max_tokens: int = 8192) -> str:
    """ユーザーの Mac で動いているローカル LLM に質問し、回答の文章を返す。"""
    if len(prompt) + len(system) > MAX_PROMPT_CHARS:
        raise ValueError(f"入力が長すぎます(上限 {MAX_PROMPT_CHARS} 文字)")
    messages = [{"role": "system", "content": system}] if system else []
    messages.append({"role": "user", "content": prompt})
    headers = {"Authorization": f"Bearer {LLM_API_KEY}"} if LLM_API_KEY else {}

    async with slot, httpx2.AsyncClient(
        base_url=LLM_BASE_URL, headers=headers, timeout=300, trust_env=False
    ) as client:
        model = LLM_MODEL
        if not model:
            r = await client.get("/models")
            r.raise_for_status()
            model = r.json()["data"][0]["id"]
        r = await client.post(
            "/chat/completions",
            json={
                "model": model,
                "messages": messages,
                "max_tokens": max(1, min(max_tokens, MAX_TOKENS)),
            },
        )
        r.raise_for_status()
        choice = r.json()["choices"][0]

    text = choice["message"].get("content") or ""
    if not text:
        raise RuntimeError(
            f"回答が空です(finish_reason={choice.get('finish_reason')})。max_tokens を増やしてください"
        )
    return text


class BearerAuth:
    def __init__(self, app, token):
        self.app = app
        self.expected = f"Bearer {token}".encode()

    async def __call__(self, scope, receive, send):
        if scope["type"] == "http":
            got = dict(scope["headers"]).get(b"authorization", b"")
            if not hmac.compare_digest(got, self.expected):
                await send({"type": "http.response.start", "status": 401,
                            "headers": [(b"www-authenticate", b"Bearer")]})
                await send({"type": "http.response.body", "body": b""})
                return
        await self.app(scope, receive, send)


def build_app():
    local = [f"127.0.0.1:{PORT}", f"localhost:{PORT}"]
    security = TransportSecuritySettings(
        allowed_hosts=local + HOSTS + [f"{h}:443" for h in HOSTS],
        allowed_origins=[f"https://{h}" for h in HOSTS],
    )
    app = mcp.streamable_http_app(
        stateless_http=True, json_response=True, transport_security=security
    )
    return BearerAuth(app, TOKEN)


if __name__ == "__main__":
    if len(TOKEN) < 32:
        sys.exit("MUSE_BRIDGE_TOKEN(32 文字以上)を設定してください。start.sh を使うと自動で作られます")
    uvicorn.run(build_app(), host="127.0.0.1", port=PORT)

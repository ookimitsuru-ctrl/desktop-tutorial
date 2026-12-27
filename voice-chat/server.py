# /// script
# requires-python = ">=3.11,<3.14"
# dependencies = [
#   "fastapi",
#   "uvicorn",
#   "httpx",
#   "python-multipart",
#   "faster-whisper==1.2.1",
#   "av>=15,<18",  # 18 以降は faster-whisper 1.2.1 と互換性がない
# ]
# ///
"""自宅の Mac で動かす音声会話サーバー。

スマホの録音 → Whisper (文字起こし) → ローカル LLM → 音声合成 → スマホで再生
"""

import asyncio
import base64
import io
import json
import os
import re
import shutil
import tempfile
from contextlib import asynccontextmanager
from pathlib import Path

import httpx
import uvicorn
from fastapi import FastAPI, Form, UploadFile
from fastapi.responses import StreamingResponse
from fastapi.staticfiles import StaticFiles
from faster_whisper import WhisperModel

PORT = int(os.getenv("PORT", "8000"))
LLM_URL = os.getenv("LLM_URL", "http://127.0.0.1:11434/v1")  # LM Studio は http://127.0.0.1:1234/v1
LLM_MODEL = os.getenv("LLM_MODEL", "gemma3:4b")
WHISPER_MODEL = os.getenv("WHISPER_MODEL", "small")
VOICEVOX_URL = os.getenv("VOICEVOX_URL", "http://127.0.0.1:50021")
VOICEVOX_SPEAKER = os.getenv("VOICEVOX_SPEAKER", "3")
SAY_VOICE = os.getenv("SAY_VOICE", "Kyoko")
SYSTEM_PROMPT = os.getenv(
    "SYSTEM_PROMPT",
    "あなたは親しみやすい会話相手です。返事は音声で読み上げられます。"
    "話し言葉の日本語で、1〜3文で短く答えてください。"
    "記号、箇条書き、絵文字、マークダウンは使わないでください。",
)
HISTORY_LIMIT = 20  # LLM に渡す直近のメッセージ数

SENTENCE = re.compile(r"[^。！？!?\n]*[。！？!?\n]+")


@asynccontextmanager
async def lifespan(app: FastAPI):
    print(f"Whisper ({WHISPER_MODEL}) を読み込み中... 初回はダウンロードに時間がかかります", flush=True)
    app.state.whisper = await asyncio.to_thread(
        WhisperModel, WHISPER_MODEL, device="cpu", compute_type="int8"
    )
    # 接続先はすべてこの Mac の中なので、プロキシ設定は無視する
    timeout = httpx.Timeout(120, connect=5)
    async with httpx.AsyncClient(timeout=timeout, trust_env=False) as client:
        app.state.http = client
        print(f"準備完了: http://127.0.0.1:{PORT}  (LLM: {LLM_MODEL})", flush=True)
        yield


app = FastAPI(lifespan=lifespan)


def transcribe(audio: bytes) -> str:
    segments, _ = app.state.whisper.transcribe(
        io.BytesIO(audio), language="ja", vad_filter=True
    )
    return "".join(s.text for s in segments).strip()


async def llm_sentences(messages: list[dict]):
    """LLM の返事を、一文できあがるごとに返す。"""
    buffer = ""
    body = {"model": LLM_MODEL, "messages": messages, "stream": True}
    async with app.state.http.stream(
        "POST", f"{LLM_URL}/chat/completions", json=body
    ) as res:
        if res.status_code != 200:
            detail = (await res.aread()).decode(errors="replace")[:300]
            raise RuntimeError(f"LLM がエラーを返しました ({res.status_code}): {detail}")
        async for line in res.aiter_lines():
            data = line.removeprefix("data:").strip()
            if not line.startswith("data:") or data == "[DONE]":
                continue
            choices = json.loads(data).get("choices")
            if not choices:
                continue
            buffer += choices[0].get("delta", {}).get("content") or ""
            while match := SENTENCE.match(buffer):
                buffer = buffer[match.end():]
                yield match.group()
    yield buffer


async def synth_voicevox(text: str) -> bytes:
    http, params = app.state.http, {"speaker": VOICEVOX_SPEAKER}
    query = await http.post(f"{VOICEVOX_URL}/audio_query", params={**params, "text": text})
    query.raise_for_status()
    wav = await http.post(f"{VOICEVOX_URL}/synthesis", params=params, json=query.json())
    wav.raise_for_status()
    return wav.content


async def synth_say(text: str) -> bytes:
    """macOS 標準の読み上げ。"""
    with tempfile.TemporaryDirectory() as tmp:
        out = Path(tmp) / "out.wav"
        proc = await asyncio.create_subprocess_exec(
            "say", "-v", SAY_VOICE, "-f", "-", "-o", str(out), "--data-format=LEI16@22050",
            stdin=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.PIPE,
        )
        _, err = await proc.communicate(text.encode())
        if proc.returncode:
            raise RuntimeError(f"say が失敗しました: {err.decode(errors='replace')}")
        return out.read_bytes()


async def synthesize(text: str) -> bytes:
    """VOICEVOX が起動していればそれを使い、なければ macOS の say を使う。"""
    try:
        return await synth_voicevox(text)
    except httpx.ConnectError:
        if shutil.which("say"):
            return await synth_say(text)
        raise RuntimeError("音声合成が使えません。VOICEVOX を起動してください。")


def answered_turns(history: list[dict]) -> list[dict]:
    """返事のある発言だけを残す。user と assistant が交互でないとエラーになる LLM があるため。"""
    turns = []
    for user, reply in zip(history, history[1:]):
        if (user["role"], reply["role"]) == ("user", "assistant"):
            turns += [
                {"role": "user", "content": user["content"]},
                {"role": "assistant", "content": reply["content"]},
            ]
    return turns[-HISTORY_LIMIT:]


def event(kind: str, **data) -> str:
    return json.dumps({"type": kind, **data}, ensure_ascii=False) + "\n"


async def talk_events(audio: bytes, history: list[dict]):
    try:
        text = await asyncio.to_thread(transcribe, audio)
        if not text:
            yield event("error", message="うまく聞き取れませんでした。もう一度話してください。")
            return
        yield event("user", text=text)

        messages = [
            {"role": "system", "content": SYSTEM_PROMPT},
            *answered_turns(history),
            {"role": "user", "content": text},
        ]
        async for sentence in llm_sentences(messages):
            sentence = re.sub(r"[*#`_]", "", sentence).strip()
            if not re.search(r"\w", sentence):
                continue
            wav = await synthesize(sentence)
            yield event("say", text=sentence, audio=base64.b64encode(wav).decode())
        yield event("done")
    except httpx.ConnectError:
        yield event("error", message=f"LLM につながりません。Ollama などが起動しているか確認してください ({LLM_URL})")
    except Exception as e:
        print(f"エラー: {e!r}", flush=True)
        yield event("error", message=str(e) or type(e).__name__)


@app.post("/api/talk")
async def talk(audio: UploadFile, history: str = Form("[]")):
    return StreamingResponse(
        talk_events(await audio.read(), json.loads(history)), media_type="application/x-ndjson"
    )


app.mount("/", StaticFiles(directory=Path(__file__).parent / "static", html=True))

if __name__ == "__main__":
    # 外には直接公開しない。スマホからは tailscale serve 経由でつなぐ。
    uvicorn.run(app, host="127.0.0.1", port=PORT, log_level="warning")

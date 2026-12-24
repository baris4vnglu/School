"""Talks to the AI model: Google Gemini or a local Ollama model.

Both offer the same OpenAI-style endpoint, so one client covers them.
"""

import asyncio
import json
import os
import re

import httpx

GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/openai"
GEMINI_MODEL = os.getenv("GEMINI_MODEL", "gemini-3.5-flash-lite")
OLLAMA_HOST = os.getenv("OLLAMA_HOST", "http://localhost:11434").rstrip("/")
OLLAMA_MODEL = os.getenv("OLLAMA_MODEL", "qwen2.5vl:3b")
TIMEOUT = httpx.Timeout(180, connect=5)


ERRORS = {
    "key": {"tr": "Gemini API anahtarı kabul edilmedi.", "en": "Gemini did not accept the API key."},
    "quota": {"tr": "Yapay zeka kotası doldu, sonra tekrar deneyin.", "en": "The AI quota is used up, try again later."},
    "model": {"tr": f"Model kurulu değil. Çalıştırın: ollama pull {OLLAMA_MODEL}", "en": f"The model is not installed. Run: ollama pull {OLLAMA_MODEL}"},
    "busy": {"tr": "Yapay zeka servisi şu an yanıt vermiyor.", "en": "The AI service is not responding right now."},
    "answer": {"tr": "Yanıt okunamadı, tekrar deneyin.", "en": "The answer could not be read, try again."},
}  # fmt: skip
RETRIES = (1, 2)  # seconds to wait after a temporary server error


class AIError(Exception):
    """An AI problem. `text(lang)` is safe to show to the user."""

    def text(self, lang: str) -> str:
        return ERRORS[self.args[0]][lang]


class Model:
    def __init__(self, kind: str, key: str = ""):
        self.kind = kind
        self.name = GEMINI_MODEL if kind == "gemini" else OLLAMA_MODEL
        self.url = (GEMINI_URL if kind == "gemini" else f"{OLLAMA_HOST}/v1") + "/chat/completions"
        self.headers = {"Authorization": f"Bearer {key or 'ollama'}"}

    def _error(self, status: int, body: str) -> AIError:
        if self.kind == "gemini" and status in (400, 401, 403) and re.search("api.?key|credential", body, re.I):
            return AIError("key")
        if status == 429:
            return AIError("quota")
        if self.kind == "ollama" and status == 404:
            return AIError("model")
        return AIError("busy")

    async def ask_json(self, prompt: str, schema: dict, image: str | None = None) -> dict:
        """One question, answered as JSON that follows `schema`."""
        content = [{"type": "text", "text": prompt}]
        if image:
            content.insert(0, {"type": "image_url", "image_url": {"url": image}})
        payload = {
            "model": self.name,
            "messages": [{"role": "user", "content": content}],
            "temperature": 0.1,
            "response_format": {"type": "json_schema", "json_schema": {"name": "answer", "schema": schema}},
        }
        try:
            async with httpx.AsyncClient(timeout=TIMEOUT) as client:
                r = await client.post(self.url, json=payload, headers=self.headers)
                for wait in RETRIES:
                    if r.status_code < 500:
                        break
                    await asyncio.sleep(wait)
                    r = await client.post(self.url, json=payload, headers=self.headers)
        except httpx.HTTPError as e:
            raise AIError("busy") from e
        if r.status_code != 200:
            raise self._error(r.status_code, r.text)
        try:
            text = r.json()["choices"][0]["message"]["content"]
            answer = json.loads(re.sub(r"^```(?:json)?|```$", "", text.strip()).strip())
        except (KeyError, IndexError, TypeError, AttributeError, ValueError) as e:
            raise AIError("answer") from e
        if not isinstance(answer, dict):
            raise AIError("answer")
        return answer

    async def stream(self, messages: list[dict]):
        """Chat reply, piece by piece."""
        payload = {"model": self.name, "messages": messages, "temperature": 0.3, "stream": True}
        try:
            async with httpx.AsyncClient(timeout=TIMEOUT) as client:
                async with client.stream("POST", self.url, json=payload, headers=self.headers) as r:
                    if r.status_code != 200:
                        raise self._error(r.status_code, (await r.aread()).decode(errors="replace"))
                    async for line in r.aiter_lines():
                        if not line.startswith("data:") or line.strip() == "data: [DONE]":
                            continue
                        choices = json.loads(line[5:]).get("choices") or [{}]
                        yield (choices[0].get("delta") or {}).get("content") or ""
        except httpx.HTTPError as e:
            raise AIError("busy") from e


async def ollama_ready() -> bool:
    try:
        async with httpx.AsyncClient(timeout=2) as client:
            r = await client.get(f"{OLLAMA_HOST}/api/tags")
            return r.status_code == 200 and any(m.get("name") == OLLAMA_MODEL for m in r.json().get("models", []))
    except (httpx.HTTPError, ValueError):
        return False


async def pick_model(key: str = "") -> Model | None:
    """Gemini when there is a key, otherwise local Ollama, otherwise none (rules only)."""
    key = key or os.getenv("GEMINI_API_KEY", "")
    if key:
        return Model("gemini", key)
    return Model("ollama") if await ollama_ready() else None

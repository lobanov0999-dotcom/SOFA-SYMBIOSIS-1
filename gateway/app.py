"""SOFA model gateway with self-hosted Ollama as the default backend.

Keep this service behind a private network or authenticated reverse proxy.
Ollama's native API is unauthenticated and must never be publicly exposed.
"""
from __future__ import annotations

import hmac
import os
from typing import Any

import httpx
from fastapi import Depends, FastAPI, Header, HTTPException, status
from pydantic import BaseModel, Field

OPENAI_RESPONSES_URL = "https://api.openai.com/v1/responses"
MAX_OUTPUT_TOKENS = 1200

app = FastAPI(title="SOFA Model Gateway", version="0.2.0")


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=8000)


class ChatResponse(BaseModel):
    answer: str


def require_gateway_token(authorization: str | None = Header(default=None)) -> None:
    expected = os.getenv("SOFA_GATEWAY_TOKEN", "")
    if not expected:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Gateway authentication is not configured",
        )
    supplied = ""
    if authorization and authorization.startswith("Bearer "):
        supplied = authorization[7:]
    if not supplied or not hmac.compare_digest(supplied, expected):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Unauthorized",
            headers={"WWW-Authenticate": "Bearer"},
        )


def extract_output_text(payload: dict[str, Any]) -> str:
    """Extract visible assistant text from a Responses API payload."""
    parts: list[str] = []
    for item in payload.get("output", []):
        if not isinstance(item, dict) or item.get("type") != "message":
            continue
        for content in item.get("content", []):
            if (
                isinstance(content, dict)
                and content.get("type") == "output_text"
                and isinstance(content.get("text"), str)
            ):
                parts.append(content["text"])
    answer = "\n".join(part for part in parts if part.strip()).strip()
    if not answer:
        raise ValueError("Provider returned no output text")
    return answer


async def call_ollama(message: str) -> str:
    """Run inference against the private, self-hosted Ollama runtime."""
    base_url = os.getenv("OLLAMA_BASE_URL", "http://127.0.0.1:11434").rstrip("/")
    model = os.getenv("OLLAMA_MODEL", "").strip()
    if not model:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Self-hosted model is not configured",
        )
    # Deployment policy: keep Ollama on loopback. Do not point this at a
    # public endpoint or expose Ollama's unauthenticated API to the internet.
    if not base_url.startswith("http://127.0.0.1:") and not base_url.startswith("http://localhost:"):
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Ollama endpoint must remain on server loopback",
        )
    payload = {
        "model": model,
        "messages": [{"role": "user", "content": message}],
        "stream": False,
    }
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(120.0)) as client:
            response = await client.post(f"{base_url}/api/chat", json=payload)
            response.raise_for_status()
            data = response.json()
            answer = data.get("message", {}).get("content", "")
            if not isinstance(answer, str) or not answer.strip():
                raise ValueError("Self-hosted model returned no output text")
            return answer.strip()
    except httpx.TimeoutException:
        raise HTTPException(
            status_code=status.HTTP_504_GATEWAY_TIMEOUT,
            detail="Self-hosted model timed out",
        ) from None
    except httpx.HTTPStatusError:
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="Self-hosted model request failed",
        ) from None
    except (httpx.RequestError, ValueError, AttributeError):
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="Self-hosted model response could not be processed",
        ) from None


async def call_openai(message: str) -> str:
    """Optional external backend; not required for private-node operation."""
    api_key = os.getenv("OPENAI_API_KEY", "")
    model = os.getenv("OPENAI_MODEL", "").strip()
    if not api_key or not model:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Optional external model provider is not configured",
        )
    payload = {
        "model": model,
        "input": message,
        "max_output_tokens": MAX_OUTPUT_TOKENS,
        "store": False,
    }
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(45.0)) as client:
            response = await client.post(
                OPENAI_RESPONSES_URL,
                headers={
                    "Authorization": f"Bearer {api_key}",
                    "Content-Type": "application/json",
                },
                json=payload,
            )
            response.raise_for_status()
            return extract_output_text(response.json())
    except httpx.TimeoutException:
        raise HTTPException(
            status_code=status.HTTP_504_GATEWAY_TIMEOUT,
            detail="External model provider timed out",
        ) from None
    except httpx.HTTPStatusError as exc:
        if exc.response.status_code == 429:
            code = status.HTTP_503_SERVICE_UNAVAILABLE
            detail = "External model provider is temporarily rate limited"
        else:
            code = status.HTTP_502_BAD_GATEWAY
            detail = "External model provider request failed"
        raise HTTPException(status_code=code, detail=detail) from None
    except (httpx.RequestError, ValueError):
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="External model provider response could not be processed",
        ) from None


async def call_model(message: str) -> str:
    backend = os.getenv("SOFA_MODEL_BACKEND", "ollama").strip().lower()
    if backend == "ollama":
        return await call_ollama(message)
    if backend == "openai":
        return await call_openai(message)
    raise HTTPException(
        status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
        detail="Configured model backend is not supported",
    )


@app.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok", "service": "sofa-model-gateway"}


@app.post(
    "/v1/chat",
    response_model=ChatResponse,
    dependencies=[Depends(require_gateway_token)],
)
async def chat(request: ChatRequest) -> ChatResponse:
    answer = await call_model(request.message)
    return ChatResponse(answer=answer)

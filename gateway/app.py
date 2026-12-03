"""Minimal stateless SOFA neural gateway prototype.

This service is intended for local development behind HTTPS and a trusted
deployment boundary. Do not expose it publicly without production auth,
rate limiting, secret management, and operational hardening.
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

app = FastAPI(title="SOFA Neural Gateway", version="0.1.0")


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


async def call_openai(message: str) -> str:
    api_key = os.getenv("OPENAI_API_KEY", "")
    if not api_key:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Model provider is not configured",
        )

    model = os.getenv("OPENAI_MODEL", "").strip()
    if not model:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Model provider model is not configured",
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
            detail="Model provider timed out",
        ) from None
    except httpx.HTTPStatusError as exc:
        # Do not forward provider response bodies; they may contain sensitive data.
        if exc.response.status_code == 429:
            code = status.HTTP_503_SERVICE_UNAVAILABLE
            detail = "Model provider is temporarily rate limited"
        else:
            code = status.HTTP_502_BAD_GATEWAY
            detail = "Model provider request failed"
        raise HTTPException(status_code=code, detail=detail) from None
    except (httpx.RequestError, ValueError):
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="Model provider response could not be processed",
        ) from None


@app.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok", "service": "sofa-neural-gateway"}


@app.post(
    "/v1/chat",
    response_model=ChatResponse,
    dependencies=[Depends(require_gateway_token)],
)
async def chat(request: ChatRequest) -> ChatResponse:
    answer = await call_openai(request.message)
    return ChatResponse(answer=answer)

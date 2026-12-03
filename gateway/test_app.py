import os

import pytest
from fastapi.testclient import TestClient

import app as gateway


@pytest.fixture
def client(monkeypatch):
    monkeypatch.setenv("SOFA_GATEWAY_TOKEN", "test-only-token")
    return TestClient(gateway.app)


def test_health_is_available(client):
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["status"] == "ok"


def test_chat_rejects_missing_auth(client):
    response = client.post("/v1/chat", json={"message": "hello"})
    assert response.status_code == 401


def test_chat_rejects_wrong_auth(client):
    response = client.post(
        "/v1/chat",
        headers={"Authorization": "Bearer wrong"},
        json={"message": "hello"},
    )
    assert response.status_code == 401


def test_chat_calls_selected_model_and_returns_answer(client, monkeypatch):
    async def fake_model(message: str) -> str:
        assert message == "hello SOFA"
        return "Hello. I am ready."

    monkeypatch.setattr(gateway, "call_model", fake_model)
    response = client.post(
        "/v1/chat",
        headers={"Authorization": "Bearer test-only-token"},
        json={"message": "hello SOFA"},
    )
    assert response.status_code == 200
    assert response.json() == {"answer": "Hello. I am ready."}


def test_chat_rejects_oversized_message(client):
    response = client.post(
        "/v1/chat",
        headers={"Authorization": "Bearer test-only-token"},
        json={"message": "x" * 8001},
    )
    assert response.status_code == 422


def test_default_backend_is_self_hosted_ollama(monkeypatch):
    monkeypatch.delenv("SOFA_MODEL_BACKEND", raising=False)
    monkeypatch.setenv("OLLAMA_MODEL", "test-model")
    called = {}

    async def fake_ollama(message: str) -> str:
        called["message"] = message
        return "local response"

    monkeypatch.setattr(gateway, "call_ollama", fake_ollama)
    assert __import__("asyncio").run(gateway.call_model("hello")) == "local response"
    assert called["message"] == "hello"


def test_ollama_requires_explicit_model(monkeypatch):
    monkeypatch.delenv("OLLAMA_MODEL", raising=False)
    with pytest.raises(gateway.HTTPException) as error:
        __import__("asyncio").run(gateway.call_ollama("hello"))
    assert error.value.status_code == 503


def test_ollama_refuses_non_loopback_endpoint(monkeypatch):
    monkeypatch.setenv("OLLAMA_MODEL", "test-model")
    monkeypatch.setenv("OLLAMA_BASE_URL", "https://public.example")
    with pytest.raises(gateway.HTTPException) as error:
        __import__("asyncio").run(gateway.call_ollama("hello"))
    assert error.value.status_code == 503


def test_unknown_backend_fails_closed(monkeypatch):
    monkeypatch.setenv("SOFA_MODEL_BACKEND", "unknown")
    with pytest.raises(gateway.HTTPException) as error:
        __import__("asyncio").run(gateway.call_model("hello"))
    assert error.value.status_code == 503


def test_provider_output_parser():
    payload = {
        "output": [
            {
                "type": "message",
                "content": [
                    {"type": "output_text", "text": "First line"},
                    {"type": "output_text", "text": "Second line"},
                ],
            }
        ]
    }
    assert gateway.extract_output_text(payload) == "First line\nSecond line"


def test_provider_output_parser_rejects_empty_text():
    with pytest.raises(ValueError):
        gateway.extract_output_text({"output": []})

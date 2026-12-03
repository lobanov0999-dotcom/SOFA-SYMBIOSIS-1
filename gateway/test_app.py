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


def test_chat_calls_provider_and_returns_answer(client, monkeypatch):
    async def fake_provider(message: str) -> str:
        assert message == "hello SOFA"
        return "Hello. I am ready."

    monkeypatch.setattr(gateway, "call_openai", fake_provider)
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

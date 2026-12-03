# SOFA Neural Gateway prototype

A minimal, stateless server-side adapter for the OpenAI Responses API.

## Local development

Requires Python 3.11+.

```sh
cd gateway
python -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
export SOFA_GATEWAY_TOKEN="replace-with-a-long-random-development-token"
export OPENAI_API_KEY="set-this-only-in-your-server-environment"
export OPENAI_MODEL="gpt-6.2-astra"
uvicorn app:app --host 127.0.0.1 --port 8080
```

Health check:

```sh
curl http://127.0.0.1:8080/health
```

Chat request:

```sh
curl http://127.0.0.1:8080/v1/chat \
  -H "Authorization: Bearer $SOFA_GATEWAY_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"message":"Hello from SOFA"}'
```

Run tests:

```sh
pip install -r requirements.txt
pytest -q
```

## Important limitations

- Development prototype only; do not expose publicly as-is.
- The gateway token is a temporary shared-secret development boundary, not suitable as a secret embedded in an Android APK.
- No HTTPS termination, production identity/session issuance, rate limiting, quota enforcement, or deployment configuration is included.
- No prompt/response persistence is implemented. Requests use `store: false`.
- No journal, notes, CORE-10 state, device identifiers, or other app context is sent.
- No model tools or autonomous actions are enabled.
- Android remains offline; this code does not add INTERNET permission or change the APK.
- A successful mocked test does not prove live API connectivity. A real provider request requires a server-side API key and may incur usage charges.

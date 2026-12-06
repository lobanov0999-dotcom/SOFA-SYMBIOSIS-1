# SOFA-LINK relay (reference deployment)

This is a small reference relay for the Android HTTPS adapter. It is **not deployed** by this repository.

## What it does

- Listens only on `127.0.0.1:8765`; expose it through Caddy or another TLS reverse proxy.
- Authenticates a dedicated relay bearer token using constant-time comparison.
- Accepts only valid `SOFA-LINK/1.0 CHAT_REQUEST` envelopes with `CLOUD_ALLOWED` privacy and a unique scoped approval reference.
- Rejects stale, malformed, oversized, wrong-route, or replayed requests.
- Calls an OpenAI-compatible Chat Completions endpoint using a server-side API key.
- Returns a correlated `CHAT_RESPONSE` envelope.
- Stores only hashes of consumed approval references and request IDs in SQLite; it does not store prompts or model responses.
- Applies a small in-memory request rate limit.

## Configure

Use Python 3.10+ and set these environment variables in the server's secret manager or service environment:

- `SOFA_RELAY_TOKEN`: a random, dedicated client-to-relay secret (not the provider key)
- `MODEL_BASE_URL`: trusted HTTPS OpenAI-compatible API base URL, e.g. `https://api.openai.com/v1`
- `MODEL_API_KEY`: provider API key, server-side only
- `MODEL_NAME`: model identifier supported by that provider
- Optional: `SOFA_RELAY_DB`, `SOFA_RELAY_PORT`

Generate a relay token on the server with `openssl rand -hex 32`. Never commit it or paste it into source code.

Run:

```sh
python3 relay/sofa_relay.py
```

Then configure Caddy using [Caddyfile.example](Caddyfile.example), replacing the example domain. Caddy terminates public TLS and proxies to the loopback-only process. Do not expose port 8765 directly to the internet.

## Connect Android

In SOFA Chat, select **Передать контекст через HTTPS-релей**. Enter the public HTTPS URL ending in `/v1/messages` and the dedicated `SOFA_RELAY_TOKEN`. Both values are used for that send only; the Android app does not persist them. Review the displayed context preview and press **Передать** to approve that one transfer.

The relay uses `MODEL_API_KEY` only on the server. A ChatGPT subscription is not itself an API key; API billing and credentials are managed separately by the chosen provider.

## Limits and security notes

- This is a reference implementation, not a production security audit.
- The server must be kept patched, protected by a firewall, and run under a restricted service account.
- The bearer token is a shared secret; rotate it if exposed.
- The approval reference is an audit/replay key, not a cryptographic signature proving the Android UI was used. Server authentication and explicit UI confirmation are separate safeguards.
- The in-memory rate limiter resets on process restart and is not a substitute for edge rate limiting.
- Model output is untrusted text. The Android client validates its envelope and correlation ID and never executes it.
- No relay URL, credentials, or provider account are included in this repository.

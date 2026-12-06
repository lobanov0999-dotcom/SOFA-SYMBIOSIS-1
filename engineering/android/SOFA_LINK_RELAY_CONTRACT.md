# SOFA-LINK/1.0 — HTTPS relay contract

Status: client adapter implemented; a compatible relay server is not deployed or configured.

## Endpoint

- Method: `POST`
- URL: user-configured HTTPS URL ending in the relay's message handler
- Authentication: `Authorization: Bearer <temporary-user-supplied-token>`
- Content type: `application/json; charset=utf-8`
- Redirects: rejected by the Android client
- Cleartext HTTP: disabled in the Android manifest
- Request and response bodies: maximum 64 KiB on the Android client

The Android app does not persist the endpoint or bearer token. The token is held in memory for the single send operation. Never put a model-provider API key in the Android app.

## Request

The client sends one `SofaLinkEnvelope` with:
- `protocol`: `SOFA-LINK/1.0`
- `from`: `android-local`
- `to`: `cloud-runtime`
- `kind`: `CHAT_REQUEST`
- `privacy`: `CLOUD_ALLOWED`
- `approvalRef`: unique `single-use:<uuid>` reference created after the user presses **Передать**
- `payload.text`: only the selected/exported recent chat context
- `payload.content_type`: `text/plain`

The approval reference is an audit/idempotency key, not a cryptographic signature. A server should authenticate the bearer token, record each approval reference, and reject duplicate references. Do not interpret a client-provided reference as proof that a modified client obtained consent.

## Successful response

Return HTTP 200 with a JSON `SofaLinkEnvelope`:
- `protocol`: `SOFA-LINK/1.0`
- `from`: `cloud-runtime`
- `to`: `android-local`
- `kind`: `CHAT_RESPONSE`
- `correlationId`: exact `messageId` from the request
- `createdAt`: timezone-qualified ISO-8601 timestamp
- `expiresAt`: optional future timestamp
- `payload.text`: plain-text model response

The Android client rejects malformed, expired, misrouted, wrong-kind, or incorrectly correlated responses. It imports only `payload.text` into the chat. Non-2xx responses are shown as transport errors and are not imported.

## Server-side requirements

1. Terminate TLS with a valid certificate; do not redirect requests.
2. Keep provider API keys only on the server, in a secret manager/environment configuration.
3. Authenticate and rate-limit clients; impose request and response size limits.
4. Deduplicate `approvalRef` values and request `messageId` values.
5. Treat `payload.text` as untrusted user content. Never execute it as a command.
6. Return only a correlated `CHAT_RESPONSE`; do not return tool instructions or CORE update commands.
7. Do not persist chat content unless the server operator and user have explicitly agreed to that retention.
8. Do not use this relay to change CORE-10, read the local journal, or run arbitrary Android actions.

## Current limitation

This repository contains the Android HTTPS client and contract tests. It does not contain a deployed relay URL, user token, or model-provider credentials. Until a compatible server is deployed and configured, the HTTPS button cannot complete an external-model exchange. The local chat and Android share/import path continue to work independently.

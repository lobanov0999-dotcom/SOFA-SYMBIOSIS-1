# SOFA Mobile Mailbox (free-tier bridge)

This is a lightweight bridge for a phone-only workflow. ChatGPT calls the mailbox through a **custom GPT Action**; the SOFA Android app polls its inbox while the chat screen is open and posts replies. No VPS or home computer is required. A Cloudflare Worker + D1 database can run on their free tiers, subject to current provider limits.

## Important limitation

A normal ChatGPT conversation cannot call an arbitrary URL just because the app has an endpoint. To send messages automatically from ChatGPT, configure the OpenAPI Action in a custom GPT and use that GPT for the conversation. Availability of GPT creation/actions depends on the ChatGPT account and plan. If Actions are unavailable, this bridge cannot be invoked from the ordinary chat without another supported connector.

## Cloudflare setup

1. Create a Cloudflare account and a Worker.
2. Create a D1 database named `sofa-mailbox`.
3. Run `schema.sql` against that database.
4. Deploy `worker.js` as the Worker entry point.
5. Bind the D1 database to the Worker as `DB`.
6. Add Worker secrets `CHATGPT_TOKEN` and `PHONE_TOKEN`. Use two different long random values. Never commit either secret.
7. Note the Worker HTTPS URL.

## ChatGPT Action

1. In GPT builder, create a private GPT named SOFA LINK.
2. Add `openapi.yaml` as its Action schema and replace `YOUR-WORKER.workers.dev` with the deployed Worker hostname.
3. Configure API-key authentication using Bearer and the `CHATGPT_TOKEN`.
4. Keep the GPT private. The Action can send a message to SOFA and retrieve replies.

## Android

The Android chat now has an **Enable automatic exchange** control. Configure it once with the Worker URL and the separate `PHONE_TOKEN`; the app encrypts that token with Android Keystore. While the SOFA chat screen is foregrounded, it polls `GET /v1/inbox` every five seconds and inserts new messages into local SQLite. Use **Send SOFA reply through bridge** to post a composed reply with `POST /v1/replies`. Polling pauses when the chat screen closes and resumes when reopened. The local language model is not yet wired to generate replies automatically.

## Privacy and safety

- This is a relay, not end-to-end encryption. The Worker and D1 provider process message text.
- Do not send passwords, API keys, private journal exports, or sensitive data.
- Keep the custom GPT private and use distinct random secrets.
- The Worker intentionally has no model-provider key and does not execute message content.
- Messages are retained in D1 until manually deleted; add a retention/cleanup policy before routine use.
- Free-tier limits and availability can change.

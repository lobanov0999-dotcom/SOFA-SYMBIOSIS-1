# SOFA-LINK Cloudflare deployment

This Worker replaces the temporary Hello World handler on `weathered-voice-648d`.

## What it provides

- `GET /health`: health check.
- `POST /v1/messages`: SOFA-LINK/1.0 chat relay.
- Cloudflare Workers AI binding; no separate model-provider API key.
- SQLite-backed Durable Object replay guard for single-use approval references.
- Prompts and model responses are not persisted by this Worker.

The configured model is `@cf/ibm-granite/granite-4.0-h-micro`. Workers AI is usage-priced; account free allowances and current pricing are controlled by Cloudflare and are not guaranteed by this repository.

## One-time GitHub setup required

GitHub Actions cannot deploy into a Cloudflare account without credentials. Add these three repository Actions secrets:

- `CLOUDFLARE_API_TOKEN`: Cloudflare API token with Workers Scripts edit and Workers AI read permissions for the account.
- `CLOUDFLARE_ACCOUNT_ID`: the Cloudflare account ID.
- `SOFA_RELAY_TOKEN`: a random 32-byte secret, for example generated with `openssl rand -hex 32`.

Do not put any of these values in source code, commit history, screenshots, or chat messages. The deploy workflow installs the relay token as a Worker secret.

After these secrets exist, the workflow deploys on changes to this folder or by manual dispatch. The Android app's relay endpoint is:

`https://weathered-voice-648d.lobanov0999.workers.dev/v1/messages`

The Android app must be given the same relay token through its existing one-message relay UI. Never embed the token in the APK or commit it.

## Safety boundary

The Worker only answers chat requests explicitly marked `CLOUD_ALLOWED` and carrying a single-use approval reference. It does not expose Android device-control operations and cannot modify CORE-10.

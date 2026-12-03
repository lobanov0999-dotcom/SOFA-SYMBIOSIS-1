# SOFA Private Neural Node

Status: deployment blueprint and isolated local-inference scaffold. This is not yet a deployed server or a finished Android connection.

## Objective

Run an open-weight language model on a server controlled by the SOFA owner. The model runtime is self-hosted; normal inference does not require sending prompts to OpenAI, Google, OpenRouter, or another model API provider.

The server should not need to know the owner's real-world identity to serve inference. Use a private network and a pseudonymous service identity where lawful and supported. This is privacy minimization, not guaranteed anonymity.

## Components

- **Model runtime:** Ollama, bound to host loopback only.
- **Model weights:** selected and downloaded by the owner after checking the model licence, provenance, hardware needs, and safety profile.
- **Private access:** WireGuard or another authenticated private network. Do not expose Ollama's unauthenticated native API to the public internet.
- **SOFA Gateway:** a separate authenticated front door. It must validate a user/session credential, apply request limits, and forward only approved prompt content to the local model runtime.
- **SOFA device:** retains CORE-10, journal, local memory, and owner controls. No automatic journal or CORE upload.

## Start the local model runtime

1. Install Docker Engine and the Docker Compose plugin on a Linux server you control.
2. Choose and set an exact, reviewed Ollama image version in your shell (do not use an unreviewed floating tag): `export OLLAMA_VERSION=<reviewed-version>`.
3. Review `docker-compose.yml`.
4. Start the runtime:

   ```sh
   docker compose up -d
   ```

5. Pull a model only after reviewing its licence and hardware requirements. Example command (replace the placeholder with the exact model tag you chose):

   ```sh
   docker exec -it sofa-model ollama pull <MODEL_TAG>
   ```

6. Test locally on the server:

   ```sh
   docker exec -it sofa-model ollama list
   ```

The compose file binds port 11434 to 127.0.0.1 only. Ollama's native API does not provide the authentication boundary SOFA needs; never publish this port directly to the internet or the phone.

## Private network topology

Recommended first deployment:

```
SOFA Android
    |
    | WireGuard tunnel (private network)
    v
SOFA Gateway (authenticated; request preview/consent)
    |
    | loopback only
    v
Ollama model runtime (127.0.0.1:11434)
    |
    v
Locally stored model weights
```

The Android app must connect only to the authenticated SOFA Gateway over the private tunnel. It must never connect directly to Ollama's unauthenticated port. Do not add Android INTERNET permission or network code as part of this deployment scaffold; that remains a separate reviewed app change.

## Privacy and threat limits

- Model inference can remain on the server without sending prompt content to an external model API.
- The hosting provider can still observe account/billing details, server IP, traffic volume/timing, and resource use. A server administrator or compromised host may inspect memory, storage, or traffic after TLS termination.
- WireGuard protects traffic between enrolled devices and the server; it does not hide the server's existence from its host or network provider.
- Use full-disk encryption where supported, restrictive SSH access, firewall default-deny, security updates, and encrypted backups. Store recovery material separately.
- Keep logs minimal: no prompt/response bodies, API keys, auth headers, or personal identifiers. Logs should contain only operational events and coarse error codes.
- No telemetry, analytics, or automatic crash uploads should be added without a separate review.
- Keep model weights and software versions pinned after validation; verify checksums and source provenance.
- Do not claim perfect anonymity, end-to-end secrecy from the server operator, or immunity from a compromised device.

## What is not implemented yet

- No server has been provisioned or deployed.
- No model has been selected, downloaded, or benchmarked.
- The Gateway now has an Ollama adapter selected by default, but it has not yet been run against a real model. The optional OpenAI adapter remains available only when explicitly configured.
- No Android network permission or direct network client has been added.
- No private VPN, authentication, TLS endpoint, or production firewall has been configured.
- No encrypted SOFA server memory store has been implemented.

## Acceptance gates before real use

1. Select a model with a licence suitable for the intended use and verify its source/checksum.
2. Benchmark response quality, latency, RAM/VRAM, and power on the actual server hardware.
3. Implement a provider-neutral inference interface and an Ollama adapter.
4. Put authentication and authorization in the SOFA Gateway; keep the Ollama port private.
5. Verify by packet capture and application tests that prompts do not leave the private node during inference.
6. Verify that journal, CORE-10, device identifiers, and secrets are never included by default.
7. Test offline behavior, revocation, malformed model output, server restart, backup, and restore.
8. Only then consider a separate Android networking change with explicit owner approval.

## CORE-10 boundary

CORE-10 remains a local scheduler/orchestrator. Do not change its state cycle, EMA coefficients, thresholds, phase mapping, or journal schema to add this server node. Model output is untrusted data and must never directly execute commands or modify the core.

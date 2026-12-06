const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
  "x-content-type-options": "nosniff"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}

function bearer(request) {
  const value = request.headers.get("authorization") || "";
  return value.startsWith("Bearer ") ? value.slice(7).trim() : "";
}

function equalSecret(a, b) {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

function authorized(request, expected) {
  return equalSecret(bearer(request), expected);
}

async function bodyJson(request) {
  if (!(request.headers.get("content-type") || "").toLowerCase().includes("application/json")) {
    throw new Error("content_type");
  }
  const length = Number(request.headers.get("content-length") || 0);
  if (length > 16384) throw new Error("too_large");
  const body = await request.json();
  if (!body || typeof body !== "object" || Array.isArray(body)) throw new Error("invalid_json");
  return body;
}

function validText(value) {
  return typeof value === "string" && value.trim().length > 0 && value.length <= 12000;
}

async function insertMessage(db, direction, text) {
  const id = crypto.randomUUID();
  const createdAt = new Date().toISOString();
  await db.prepare(
    "INSERT INTO mailbox_messages (id, direction, body, created_at) VALUES (?, ?, ?, ?)"
  ).bind(id, direction, text.trim(), createdAt).run();
  return { id, direction, text: text.trim(), created_at: createdAt };
}

async function listMessages(db, direction, after, limit = 20) {
  const cursor = after || "";
  const result = await db.prepare(
    "SELECT id, body, created_at FROM mailbox_messages WHERE direction = ? AND id > ? ORDER BY created_at ASC LIMIT ?"
  ).bind(direction, cursor, Math.min(Math.max(Number(limit) || 20, 1), 50)).all();
  return (result.results || []).map(row => ({
    id: row.id, text: row.body, created_at: row.created_at
  }));
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: {
        "access-control-allow-origin": "https://chatgpt.com",
        "access-control-allow-methods": "GET, POST, OPTIONS",
        "access-control-allow-headers": "authorization, content-type"
      }});
    }
    if (!env.DB || !env.CHATGPT_TOKEN || !env.PHONE_TOKEN) {
      return json({ error: "server_not_configured" }, 503);
    }

    try {
      if (url.pathname === "/v1/messages" && request.method === "POST") {
        if (!authorized(request, env.CHATGPT_TOKEN)) return json({ error: "unauthorized" }, 401);
        const body = await bodyJson(request);
        if (!validText(body.text)) return json({ error: "invalid_text" }, 400);
        const message = await insertMessage(env.DB, "to_sofa", body.text);
        return json({ accepted: true, message });
      }

      if (url.pathname === "/v1/inbox" && request.method === "GET") {
        if (!authorized(request, env.PHONE_TOKEN)) return json({ error: "unauthorized" }, 401);
        const messages = await listMessages(env.DB, "to_sofa", url.searchParams.get("after"), url.searchParams.get("limit"));
        return json({ messages });
      }

      if (url.pathname === "/v1/replies" && request.method === "POST") {
        if (!authorized(request, env.PHONE_TOKEN)) return json({ error: "unauthorized" }, 401);
        const body = await bodyJson(request);
        if (!validText(body.text)) return json({ error: "invalid_text" }, 400);
        const message = await insertMessage(env.DB, "to_chatgpt", body.text);
        return json({ accepted: true, message });
      }

      if (url.pathname === "/v1/replies" && request.method === "GET") {
        if (!authorized(request, env.CHATGPT_TOKEN)) return json({ error: "unauthorized" }, 401);
        const messages = await listMessages(env.DB, "to_chatgpt", url.searchParams.get("after"), url.searchParams.get("limit"));
        return json({ messages });
      }

      return json({ error: "not_found" }, 404);
    } catch (error) {
      const code = error && error.message;
      if (code === "content_type") return json({ error: "application_json_required" }, 415);
      if (code === "too_large") return json({ error: "request_too_large" }, 413);
      if (code === "invalid_json") return json({ error: "invalid_json" }, 400);
      return json({ error: "internal_error" }, 500);
    }
  }
};

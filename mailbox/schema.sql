CREATE TABLE IF NOT EXISTS mailbox_messages (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  direction TEXT NOT NULL CHECK (direction IN ('to_sofa', 'to_chatgpt')),
  body TEXT NOT NULL CHECK (length(body) BETWEEN 1 AND 12000),
  created_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_mailbox_direction_id
  ON mailbox_messages(direction, id);

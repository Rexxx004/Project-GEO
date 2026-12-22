CREATE TABLE IF NOT EXISTS tiktok_sessions (
  session_hash TEXT PRIMARY KEY,
  encrypted_tokens TEXT NOT NULL,
  access_expires_at INTEGER NOT NULL,
  refresh_expires_at INTEGER NOT NULL,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_tiktok_sessions_refresh_expiry ON tiktok_sessions(refresh_expires_at);

CREATE TABLE IF NOT EXISTS tiktok_oauth_tickets (
  ticket_hash TEXT PRIMARY KEY,
  encrypted_payload TEXT NOT NULL,
  expires_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_tiktok_oauth_tickets_expiry ON tiktok_oauth_tickets(expires_at);

CREATE TABLE IF NOT EXISTS tiktok_webhook_events (
  log_id TEXT PRIMARY KEY,
  event_type TEXT NOT NULL,
  payload_json TEXT NOT NULL,
  received_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_tiktok_webhook_events_received_at ON tiktok_webhook_events(received_at);

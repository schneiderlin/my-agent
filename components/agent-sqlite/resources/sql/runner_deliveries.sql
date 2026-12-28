-- Durable Runner dispatch intents and their result/ACK handoff. One row per
-- logical tool execution, keyed by its stable idempotency key, so Server
-- restarts and reconnections resend the same handoff instead of a new one.
CREATE TABLE IF NOT EXISTS runner_deliveries (
  execution_key TEXT PRIMARY KEY, request_edn TEXT NOT NULL,
  result_edn TEXT, phase TEXT NOT NULL
  CHECK (phase IN ('pending', 'ack', 'done'))
);

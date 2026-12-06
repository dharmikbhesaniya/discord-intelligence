-- M8: now() is the transaction START time in PostgreSQL. Timestamps used for latency, cooldowns and caps must be
-- the real moment the row is written, so use clock_timestamp() as the default.
alter table source_event alter column received_at set default clock_timestamp();
alter table decision alter column created_at set default clock_timestamp();
alter table delivery_outbox alter column created_at set default clock_timestamp();

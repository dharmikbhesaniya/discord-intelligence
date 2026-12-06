-- M3: message journal (bot blueprint §7 source_event). One row per message revision.
-- Text is AES-256-GCM encrypted and removed at content_expires_at (V-PRIV-02); deletes remove it at once (F6).
-- Understanding columns (features, signals, cluster) arrive with M5.

create table source_event (
    event_id            uuid primary key default gen_random_uuid(),
    guild_id            bigint not null references guild on delete cascade,
    channel_id          bigint not null,        -- the text/announcement/forum channel (thread parent for threads)
    thread_id           bigint,                 -- set when the message is in a thread or forum post
    message_id          bigint not null,
    revision            int not null check (revision >= 1),
    op                  text not null check (op in ('CREATE', 'EDIT', 'DELETE')),
    origin              text not null check (origin in ('LIVE', 'BACKFILL')),
    author_id           bigint not null,
    author_is_bot       boolean not null default false,
    created_at          timestamptz not null,   -- when the message was posted (Discord timestamp)
    edited_at           timestamptz,            -- Discord edit timestamp of this revision
    received_at         timestamptz not null default now(),
    content_enc         bytea,                  -- null: no opted-in members, TTL 0, expired, deleted, or empty
    content_hash        bytea,                  -- HMAC-SHA256 of the normalized text; detects no-op edits
    content_expires_at  timestamptz,
    mentions            jsonb not null default '{}',
    reply_to_message_id bigint,
    attachments         int not null default 0,
    embeds              int not null default 0,
    unique (message_id, revision)
);
create index source_event_channel_created on source_event (channel_id, created_at);
create index source_event_message on source_event (message_id);
create index source_event_content_expiry on source_event (content_expires_at) where content_enc is not null;

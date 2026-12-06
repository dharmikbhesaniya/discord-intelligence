-- M5: understanding results, event clusters, per-member decisions and the delivery outbox (bot blueprint §6.4–6.9, §7).

alter table source_event
    add column signals      jsonb,
    add column cluster_id   uuid,
    add column processed_at timestamptz;
create index source_event_unprocessed on source_event (received_at) where processed_at is null;

create table event_cluster (
    cluster_id  uuid primary key default gen_random_uuid(),
    guild_id    bigint not null references guild on delete cascade,
    channel_id  bigint not null,
    thread_id   bigint,
    fingerprint bytea not null,
    event_type  text not null,
    state       text not null check (state in ('OPEN', 'ESCALATED', 'RESOLVED')),
    max_urgency numeric(4, 3) not null,
    first_seen  timestamptz not null default now(),
    last_seen   timestamptz not null default now()
);
create index event_cluster_fingerprint on event_cluster (fingerprint, last_seen);

create table decision (
    decision_id    uuid primary key default gen_random_uuid(),
    event_id       uuid not null references source_event on delete cascade,
    guild_id       bigint not null,
    user_id        bigint not null,
    cluster_id     uuid,
    outcome        text not null check (outcome in ('SUPPRESS', 'INBOX', 'DIGEST', 'IMMEDIATE')),
    score          numeric(4, 3) not null,
    components     jsonb not null,
    reason_codes   text[] not null,
    policy_version int not null,
    model_version  text not null,
    created_at     timestamptz not null default now(),
    unique (event_id, user_id)                               -- V-DEC-01 (an event row is one revision)
);
create index decision_user_recent on decision (guild_id, user_id, created_at);

create table delivery_outbox (
    delivery_id        uuid primary key default gen_random_uuid(),
    decision_id        uuid not null references decision on delete cascade,
    guild_id           bigint not null,
    user_id            bigint not null,
    kind               text not null default 'DM',
    priority           smallint not null,
    status             text not null check (status in ('PENDING', 'SENDING', 'SENT', 'CANCELLED', 'FAILED_DM_CLOSED', 'DEAD')),
    idempotency_key    bytea not null unique,           -- V-DLV-01
    attempts           int not null default 0,
    next_attempt_at    timestamptz not null default now(),
    discord_message_id bigint,
    last_error         text,
    created_at         timestamptz not null default now(),
    sent_at            timestamptz
);
create index delivery_outbox_ready on delivery_outbox (status, priority, next_attempt_at);

create table dead_letter (
    id             bigserial primary key,
    stage          text not null,
    event_id       uuid,
    delivery_id    uuid,
    error_code     text,
    error_detail   text,                                 -- never message content
    attempts       int not null,
    first_failed_at timestamptz not null default now(),
    last_failed_at  timestamptz not null default now(),
    resolved       boolean not null default false
);

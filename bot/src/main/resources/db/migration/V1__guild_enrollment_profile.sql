-- M2: configuration, enrollment, explicit profile rules and audit (bot blueprint §7).
-- Message, decision and delivery tables arrive with M3-M6.

create table guild (
    guild_id     bigint primary key,
    name         text not null,
    status       text not null check (status in ('ACTIVE', 'REMOVED')),
    installed_at timestamptz not null default now(),
    removed_at   timestamptz
);

create table guild_policy (
    guild_id             bigint primary key references guild on delete cascade,
    intelligence_enabled boolean not null default false,
    allow_dm             boolean not null default true,
    allow_model          boolean not null default false,
    exclude_private      boolean not null default true,
    content_ttl_hours    int not null default 24 check (content_ttl_hours between 0 and 72),
    retention_days       int not null default 30 check (retention_days between 0 and 365),
    version              int not null default 1,
    updated_by           bigint,
    updated_at           timestamptz not null default now()
);

create table guild_channel_policy (
    guild_id   bigint not null references guild on delete cascade,
    channel_id bigint not null,
    mode       text not null check (mode in ('INCLUDE', 'EXCLUDE')),
    primary key (guild_id, channel_id)
);

create table member_enrollment (
    guild_id               bigint not null references guild on delete cascade,
    user_id                bigint not null,
    status                 text not null check (status in ('OPTED_IN', 'PAUSED', 'LEFT')),
    consent_version        int not null,
    delivery_mode          text not null default 'IMMEDIATE'
                           check (delivery_mode in ('IMMEDIATE', 'IMPORTANT_ONLY', 'DIGEST_ONLY', 'QUIET')),
    digest_time            time not null default '17:00',
    timezone               text not null default 'UTC',
    quiet_start            time,
    quiet_end              time,
    max_immediate_per_hour int not null default 6 check (max_immediate_per_hour between 1 and 30),
    skip_native_pings      boolean not null default true,
    dm_available           boolean not null default true,
    enrolled_at            timestamptz not null default now(),
    updated_at             timestamptz not null default now(),
    primary key (guild_id, user_id)
);

create table attention_rule (
    rule_id    uuid primary key default gen_random_uuid(),
    guild_id   bigint not null references guild on delete cascade,
    user_id    bigint,                    -- null = server default rule
    kind       text not null check (kind in ('TOPIC', 'KEYWORD', 'CHANNEL', 'PERSON', 'EVENT_TYPE', 'ROLE_MENTION', 'REGEX', 'COMPOSITE')),
    condition  jsonb not null,
    action     text not null check (action in ('ALWAYS', 'BOOST', 'MUTE', 'NEVER')),
    weight     numeric(3, 2),
    priority   int not null default 0,
    enabled    boolean not null default true,
    version    int not null default 1,
    source     text not null default 'EXPLICIT',
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
create index attention_rule_guild_user on attention_rule (guild_id, user_id) where enabled;

create table audit_log (
    id       bigserial primary key,
    guild_id bigint,
    actor_id bigint,
    action   text not null,
    details  jsonb not null default '{}',
    at       timestamptz not null default now()
);
create index audit_log_guild_at on audit_log (guild_id, at);

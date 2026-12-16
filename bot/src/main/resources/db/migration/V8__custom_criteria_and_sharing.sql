-- Member-defined criteria (P62): custom rules are attention_rule rows with kind COMPOSITE, one row per rule.
-- Server-defined topics (P63): admins add topics that fit their server; they appear next to the built-in ones.
create table guild_topic (
    guild_id   bigint not null references guild on delete cascade,
    topic_id   text not null check (topic_id ~ '^[a-z0-9][a-z0-9-]{1,31}$'),
    terms      text[] not null check (cardinality(terms) between 1 and 20),
    created_by bigint not null,
    created_at timestamptz not null default now(),
    primary key (guild_id, topic_id)
);

-- Admin-approved alert sharing (P64): members with role_id get a summary-only alert for urgent messages in
-- channel_id even though they can't open that channel. Off unless an admin adds a row; every change is audited.
create table guild_alert_share (
    guild_id   bigint not null references guild on delete cascade,
    channel_id bigint not null,
    role_id    bigint not null,
    created_by bigint not null,
    created_at timestamptz not null default now(),
    primary key (guild_id, channel_id, role_id)
);

alter table delivery_outbox drop constraint if exists delivery_outbox_kind_check;
alter table delivery_outbox add constraint delivery_outbox_kind_check check (kind in ('DM', 'UPDATE', 'SHARED'));

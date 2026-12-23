-- DEV-28: a member's own timing controls.
-- snoozed_until: one of their rules or kinds doesn't match until then (far future = until they resume it).
-- expires_at:    a TEMPORARY row (a topic or keyword followed for a few days) stops matching then and is purged.
alter table attention_rule add column snoozed_until timestamptz;
alter table attention_rule add column expires_at timestamptz;
alter table attention_rule drop constraint if exists attention_rule_kind_check;
alter table attention_rule add constraint attention_rule_kind_check
    check (kind in ('TOPIC', 'KEYWORD', 'CHANNEL', 'PERSON', 'EVENT_TYPE', 'ROLE_MENTION', 'REGEX', 'COMPOSITE', 'CUSTOM_KIND', 'TEMPORARY'));
-- DIGEST: a member's rule whose matches go to their digest, never a DM by itself.
alter table attention_rule drop constraint if exists attention_rule_action_check;
alter table attention_rule add constraint attention_rule_action_check check (action in ('ALWAYS', 'BOOST', 'MUTE', 'NEVER', 'DIGEST'));

-- One reminder per member and message, asked for by the member. Deleted with /attention forget and with the server.
create table reminder (
    guild_id   bigint not null references guild on delete cascade,
    user_id    bigint not null,
    message_id bigint not null,
    remind_at  timestamptz not null,
    status     text not null default 'PENDING' check (status in ('PENDING', 'SENT', 'CANCELLED', 'INBOX')),
    reason     text,
    created_at timestamptz not null default now(),
    primary key (guild_id, user_id, message_id)
);
create index reminder_due on reminder (remind_at) where status = 'PENDING';

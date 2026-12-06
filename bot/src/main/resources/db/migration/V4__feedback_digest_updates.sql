-- M6: feedback, digests, edit updates (bot blueprint F5, F8, F9).

alter table decision add column digested_at timestamptz;
create index decision_digest_pending on decision (guild_id, user_id) where outcome = 'DIGEST' and digested_at is null;

alter table member_enrollment add column last_digest_on date;

alter table delivery_outbox drop constraint if exists delivery_outbox_kind_check;
alter table delivery_outbox add constraint delivery_outbox_kind_check check (kind in ('DM', 'UPDATE'));

create table feedback (
    decision_id        uuid primary key references decision on delete cascade,   -- V-FB-02: one verdict per decision
    guild_id           bigint not null,
    user_id            bigint not null,
    verdict            text not null check (verdict in ('USEFUL', 'NOT_USEFUL')),
    reason             text check (reason in ('NOT_RELEVANT', 'TOO_FREQUENT', 'ALREADY_KNEW', 'WRONG_TOPIC', 'NOT_IMPORTANT')),
    suggestion_applied boolean not null default false,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now()
);
create index feedback_guild on feedback (guild_id, created_at);

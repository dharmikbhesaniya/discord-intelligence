-- DEV-26: what a member did with a follow-up (a message that asks them something, states a deadline or an action item).
-- Only the member's own choice; the bot never marks anything done. Deleted with /attention forget and with the server.
create table follow_up_state (
    guild_id   bigint not null references guild on delete cascade,
    user_id    bigint not null,
    message_id bigint not null,
    state      text not null check (state in ('DONE', 'DISMISSED')),
    updated_at timestamptz not null default now(),
    primary key (guild_id, user_id, message_id)
);

-- DEV-29: a member's saved inbox items: a reference to the message only, never a copy of its text. Shown only while the member
-- can still open the message and the bot still has it; deleted with /attention forget, with the server, and when the message
-- itself is gone.
create table saved_item (
    guild_id   bigint not null references guild on delete cascade,
    user_id    bigint not null,
    message_id bigint not null,
    saved_at   timestamptz not null default now(),
    primary key (guild_id, user_id, message_id)
);

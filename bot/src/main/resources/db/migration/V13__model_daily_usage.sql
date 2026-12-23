-- DEV-18 (R-AI-19): AI calls made per UTC day, per job and per server, so a restart can't hand out a fresh day's budget.
-- guild_id 0 is the count across all servers (real Discord ids are never 0).
create table model_daily_usage (
    day      date        not null,
    quota    varchar(16) not null,
    guild_id bigint      not null,
    used     integer     not null check (used >= 0),
    primary key (day, quota, guild_id)
);

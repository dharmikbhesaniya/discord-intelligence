-- DEV-05: server-side web sessions. The cookie holds only a random token; this table holds its SHA-256 hash, so signing
-- out (or expiry) ends the session for every copy of the cookie, and a leaked table can't be turned back into cookies.
create table web_session (
    token_hash   bytea primary key,
    user_id      bigint not null,
    username     text not null,
    avatar_url   text,
    dev_session  boolean not null default false,
    oauth_guilds jsonb not null default '[]',
    created_at   timestamptz not null default clock_timestamp(),
    expires_at   timestamptz not null
);
create index web_session_expires on web_session (expires_at);

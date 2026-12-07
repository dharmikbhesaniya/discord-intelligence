-- Read every channel the bot can see (minus skipped ones) instead of a hand-picked list (blueprint §5 F2, V-ING-04).
-- SELECTED: only guild_channel_policy INCLUDE rows. ALL: everything except EXCLUDE rows; private channels only
-- when exclude_private is false. Members are still only told about channels they can see (V-AUTH).
alter table guild_policy add column channel_scope text not null default 'SELECTED' check (channel_scope in ('SELECTED', 'ALL'));

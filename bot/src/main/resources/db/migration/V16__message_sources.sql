-- DEV-27: optional message sources, each off until a server admin turns it on.
alter table guild_policy add column read_embeds boolean not null default false;
alter table guild_policy add column read_attachment_names boolean not null default false;
alter table guild_policy add column read_forum_tags boolean not null default false;
alter table guild_policy add column read_scheduled_events boolean not null default false;
-- A Discord scheduled event (created, changed, cancelled) is journaled like a message with this origin.
alter table source_event drop constraint source_event_origin_check;
alter table source_event add constraint source_event_origin_check check (origin in ('LIVE', 'BACKFILL', 'SCHEDULED_EVENT'));

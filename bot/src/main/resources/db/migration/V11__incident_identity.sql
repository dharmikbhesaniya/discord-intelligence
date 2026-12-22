-- DEV-09: incident identity and chronology.
-- entities:    the specific names seen in the incident's messages (redis, checkout, orders…), so two different outages in one
--              channel stay two incidents.
-- deniers:     people who said it works for them; they don't count as confirming reporters.
-- resolved_at: when the message that resolved it was posted; only a later report can reopen it.
alter table event_cluster add column entities text[] not null default '{}';
alter table event_cluster add column deniers bigint[] not null default '{}';
alter table event_cluster add column resolved_at timestamptz;

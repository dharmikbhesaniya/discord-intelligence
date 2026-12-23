-- Age-restricted (NSFW) channels are excluded unless the server's admin turns them on AND each member turns them on for
-- themselves (Discord's age gate is per person). Both default to off.
alter table guild_policy add column read_age_restricted boolean not null default false;
alter table member_enrollment add column age_restricted_opt_in boolean not null default false;

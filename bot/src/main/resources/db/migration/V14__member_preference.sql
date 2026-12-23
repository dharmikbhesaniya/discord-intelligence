-- DEV-25: a member's own choices that span servers. Deleted when the member has no server left (/attention forget).
create table member_preference (
    user_id         bigint primary key,
    combine_digests boolean not null default false,
    updated_at      timestamptz not null default now()
);

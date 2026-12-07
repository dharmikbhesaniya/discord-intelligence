-- P59: during an incident storm a member's queued urgent DMs are sent as one message.
-- A delivery carried inside another member DM is SENT with the carrier's discord_message_id and points at the carrier.
alter table delivery_outbox add column combined_into uuid references delivery_outbox on delete set null;
-- Finds a member's DM that is being sent right now (the claim skips that member's other rows).
create index delivery_outbox_sending_user on delivery_outbox (user_id) where status = 'SENDING';

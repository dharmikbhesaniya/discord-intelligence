-- DEV-15: a "wrong kind or urgency" feedback reason, and the exact reverse of an applied suggestion so it can be undone.
alter table feedback drop constraint feedback_reason_check;
alter table feedback add constraint feedback_reason_check
    check (reason in ('NOT_RELEVANT', 'TOO_FREQUENT', 'ALREADY_KNEW', 'WRONG_TOPIC', 'NOT_IMPORTANT', 'WRONG_CLASSIFICATION'));
alter table feedback add column undo jsonb;

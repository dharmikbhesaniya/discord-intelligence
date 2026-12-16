-- Members' own message kinds (P67), e.g. "Customer complaints: refund, chargeback, angry customer". One attention_rule
-- row per kind: condition {"name", "phrases", "following"}, action BOOST. A match counts like a built-in kind the member
-- follows (relevant, explicit 0.6); urgency still decides DM, digest or inbox.
alter table attention_rule drop constraint if exists attention_rule_kind_check;
alter table attention_rule add constraint attention_rule_kind_check
    check (kind in ('TOPIC', 'KEYWORD', 'CHANNEL', 'PERSON', 'EVENT_TYPE', 'ROLE_MENTION', 'REGEX', 'COMPOSITE', 'CUSTOM_KIND'));

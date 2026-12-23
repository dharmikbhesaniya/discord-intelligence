package app.attention;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Helpers for integration tests. All ids are fake. */
public final class TestData {

	private TestData() {
	}

	public static void clean(JdbcClient jdbc) {
		jdbc.sql("truncate saved_item, reminder, follow_up_state, member_preference, model_daily_usage, web_session, feedback, dead_letter, delivery_outbox, decision, event_cluster, source_event, audit_log, attention_rule, member_enrollment, guild_channel_policy, guild_policy, guild cascade").update();
	}

	/** Clean the database and reset the in-memory state the pipeline tests share (opt-in cache, access, sent DMs, rate limits). */
	public static void reset(JdbcClient jdbc, app.attention.enrollment.OptedInMembers optedInCache, SwitchableAccess access, FakeDmSender dms,
			app.attention.delivery.Dispatcher dispatcher) {
		clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
	}

	public static long count(JdbcClient jdbc, String sql, Object... params) {
		return jdbc.sql(sql).params(params).query(Long.class).single();
	}
}

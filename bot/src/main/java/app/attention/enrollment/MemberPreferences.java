package app.attention.enrollment;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** DEV-25: a member's choices across all their servers (for now: one combined daily digest instead of one per server). */
@Service
public class MemberPreferences {

	private final JdbcClient jdbc;

	MemberPreferences(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Off unless the member turned it on. */
	public boolean combineDigests(long userId) {
		return jdbc.sql("select combine_digests from member_preference where user_id = ?").param(userId).query(Boolean.class)
				.optional().orElse(false);
	}

	/** Members who chose one combined digest. */
	public java.util.Set<Long> combiningDigests() {
		return new java.util.HashSet<>(jdbc.sql("select user_id from member_preference where combine_digests").query(Long.class).list());
	}

	@Transactional
	public void setCombineDigests(long userId, boolean combine) {
		jdbc.sql("""
				insert into member_preference (user_id, combine_digests) values (?, ?)
				on conflict (user_id) do update set combine_digests = excluded.combine_digests, updated_at = now()""")
				.params(userId, combine).update();
	}

	/** V-PRIV-03: after /attention forget in their last server, nothing about the member stays. */
	@EventListener
	void on(EnrollmentChanged e) {
		if (e.status() == null) {
			jdbc.sql("""
					delete from member_preference where user_id = ?
					and not exists (select 1 from member_enrollment where user_id = ?)""").params(e.userId(), e.userId()).update();
		}
	}
}

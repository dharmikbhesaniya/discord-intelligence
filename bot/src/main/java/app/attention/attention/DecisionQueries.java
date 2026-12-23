package app.attention.attention;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Read access to decisions for other modules (inbox, digest, explanations, feedback). */
@Component
public class DecisionQueries {

	private static final String COLUMNS = "decision_id, event_id, guild_id, user_id, outcome, score, components::text, reason_codes, policy_version, model_version, created_at";

	private final JdbcClient jdbc;
	private final JsonMapper json = JsonMapper.builder().build();

	DecisionQueries(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public Optional<DecisionView> byId(UUID decisionId) {
		return jdbc.sql("select " + COLUMNS + " from decision where decision_id = ?").param(decisionId).query(this::map).optional();
	}

	/** The member's decision about the newest revision of a message. */
	public Optional<DecisionView> latestFor(long userId, long messageId) {
		return jdbc.sql("""
				select d.decision_id, d.event_id, d.guild_id, d.user_id, d.outcome, d.score, d.components::text, d.reason_codes,
				       d.policy_version, d.model_version, d.created_at
				from decision d join source_event s on s.event_id = d.event_id
				where d.user_id = ? and s.message_id = ? order by s.revision desc limit 1""")
				.params(userId, messageId).query(this::map).optional();
	}

	/** Inbox: the member's non-suppressed decisions in a server, newest first. */
	public List<DecisionView> recent(long guildId, long userId, int days, int limit, int offset) {
		return jdbc.sql("select " + COLUMNS + """
				 from decision where guild_id = ? and user_id = ? and outcome <> 'SUPPRESS'
				and created_at > now() - make_interval(days => ?) order by created_at desc limit ? offset ?""")
				.params(guildId, userId, days, limit, offset).query(this::map).list();
	}

	/** DEV-26: an incident (or other cluster) as stored: kind, state, first seen and when it was fixed. */
	public record ClusterView(UUID clusterId, long guildId, String eventType, String state, java.time.OffsetDateTime firstSeen,
			java.time.OffsetDateTime resolvedAt) {
	}

	/**
	 * DEV-26: like {@link #recent} but also the decisions not shown because Discord already pinged the member (a request that
	 * @mentions them is still something to follow up). Never those a member's own "never" setting suppressed.
	 */
	public List<DecisionView> recentForFollowUps(long guildId, long userId, int days, int limit, int offset) {
		return jdbc.sql("select " + COLUMNS + """
				 from decision where guild_id = ? and user_id = ?
				and (outcome <> 'SUPPRESS' or 'NATIVE_PING_DUPLICATE' = any(reason_codes))
				and created_at > now() - make_interval(days => ?) order by created_at desc limit ? offset ?""")
				.params(guildId, userId, days, limit, offset).query(this::map).list();
	}

	/**
	 * A member's most recent decisions in one server (newest first, at most {@code max}), for cross-server pages.
	 *
	 * @param withNativePings also the decisions not shown because Discord already pinged them (DEV-26 follow-ups)
	 */
	public List<DecisionView> recentUpTo(long guildId, long userId, int days, int max, boolean withNativePings) {
		return withNativePings ? recentForFollowUps(guildId, userId, days, max, 0) : recent(guildId, userId, days, max, 0);
	}

	/** DEV-26: the cluster a decision belongs to, if any. */
	public Optional<UUID> clusterOf(UUID decisionId) {
		return jdbc.sql("select cluster_id from decision where decision_id = ? and cluster_id is not null").param(decisionId)
				.query(UUID.class).optional();
	}

	public Optional<ClusterView> cluster(UUID clusterId) {
		return jdbc.sql("select cluster_id, guild_id, event_type, state, first_seen, resolved_at from event_cluster where cluster_id = ?")
				.param(clusterId)
				.query((rs, i) -> new ClusterView(rs.getObject(1, UUID.class), rs.getLong(2), rs.getString(3), rs.getString(4),
						rs.getObject(5, java.time.OffsetDateTime.class), rs.getObject(6, java.time.OffsetDateTime.class)))
				.optional();
	}

	/** Digest: DIGEST decisions not yet included in a digest. */
	public List<DecisionView> pendingDigest(long guildId, long userId) {
		return jdbc.sql("select " + COLUMNS + """
				 from decision where guild_id = ? and user_id = ? and outcome = 'DIGEST' and digested_at is null
				  -- DEV-16: a member held while Jev judges a close call isn't a digest item yet; after 2 minutes nobody settled
				  -- it (a failed or lost settle), so the rules' outcome — this digest item — stands.
				  and not ('AI_CLOSE_CALL_PENDING' = any(reason_codes) and created_at > now() - interval '2 minutes')
				order by created_at""")
				.params(guildId, userId).query(this::map).list();
	}

	public void markDigested(Collection<UUID> decisionIds) {
		if (!decisionIds.isEmpty()) {
			jdbc.sql("update decision set digested_at = now() where decision_id in (:ids)").param("ids", decisionIds).update();
		}
	}

	/** V-PRIV-03: /attention forget also deletes the member's decisions (and, by cascade, deliveries and feedback). */
	@org.springframework.context.event.EventListener
	void on(app.attention.enrollment.EnrollmentChanged e) {
		if (e.status() == null) {
			jdbc.sql("delete from decision where guild_id = ? and user_id = ?").params(e.guildId(), e.userId()).update();
		}
	}

	@SuppressWarnings("unchecked")
	private DecisionView map(ResultSet rs, int row) throws SQLException {
		Array reasons = rs.getArray(8);
		return new DecisionView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getLong(3), rs.getLong(4), rs.getString(5),
				rs.getBigDecimal(6), json.readValue(rs.getString(7), Map.class), Arrays.asList((String[]) reasons.getArray()), rs.getInt(9),
				rs.getString(10), rs.getObject(11, OffsetDateTime.class));
	}
}

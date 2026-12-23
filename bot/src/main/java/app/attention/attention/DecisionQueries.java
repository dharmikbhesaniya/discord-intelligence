package app.attention.attention;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Read access to decisions for other modules (inbox, digest, explanations, feedback). */
@Component
public class DecisionQueries {

	private final DecisionRepository decisions;
	private final EventClusterRepository clusters;
	private final JsonMapper json = JsonMapper.builder().build();

	DecisionQueries(DecisionRepository decisions, EventClusterRepository clusters) {
		this.decisions = decisions;
		this.clusters = clusters;
	}

	public Optional<DecisionView> byId(UUID decisionId) {
		return decisions.findById(decisionId).map(this::view);
	}

	/** The member's decision about the newest revision of a message. */
	public Optional<DecisionView> latestFor(long userId, long messageId) {
		return decisions.latestFor(userId, messageId).map(this::view);
	}

	/** Inbox: the member's non-suppressed decisions in a server, newest first. */
	public List<DecisionView> recent(long guildId, long userId, int days, int limit, int offset) {
		return views(decisions.recent(guildId, userId, days, limit, offset));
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
		return views(decisions.recentForFollowUps(guildId, userId, days, limit, offset));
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
		return decisions.clusterOf(decisionId);
	}

	public Optional<ClusterView> cluster(UUID clusterId) {
		return clusters.findById(clusterId).map(EventClusterEntity::toView);
	}

	/** Digest: DIGEST decisions not yet included in a digest (a close call still with Jev waits up to 2 minutes, DEV-16). */
	public List<DecisionView> pendingDigest(long guildId, long userId) {
		return views(decisions.pendingDigest(guildId, userId));
	}

	public void markDigested(Collection<UUID> decisionIds) {
		if (!decisionIds.isEmpty()) {
			decisions.markDigested(decisionIds);
		}
	}

	/** V-PRIV-03: /attention forget also deletes the member's decisions (and, by cascade, deliveries and feedback). */
	@org.springframework.context.event.EventListener
	void on(app.attention.enrollment.EnrollmentChanged e) {
		if (e.status() == null) {
			decisions.deleteForMember(e.guildId(), e.userId());
		}
	}

	private List<DecisionView> views(List<DecisionEntity> rows) {
		List<DecisionView> out = new ArrayList<>(rows.size());                    // mutable, as callers may sort it
		rows.forEach(d -> out.add(view(d)));
		return out;
	}

	@SuppressWarnings("unchecked")
	private DecisionView view(DecisionEntity d) {
		return d.toView(json.readValue(d.components(), Map.class));
	}
}

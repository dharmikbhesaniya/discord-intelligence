package app.attention.attention;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The decision policy from the contract file bot/contracts/policy/policy-v1.json (classpath policy/). */
@Component
public class Policy {

	final int version;
	final BigDecimal wRelevance, wUrgencyOrAction, wExplicit;
	final BigDecimal immediate, digest, inbox;
	final BigDecimal lowSignificanceMax, lowSignificanceCap;
	final BigDecimal minConfidenceImmediate;
	final BigDecimal backfillMaxAgeMinutes;
	final List<String> criticalTypes;
	final BigDecimal criticalMinUrgency;
	final int cooldownMinutes;
	final BigDecimal floorInboxMinMatch, floorDigestMinRelevance, floorDigestMinExplicit;
	final Map<String, BigDecimal> significance = new HashMap<>();

	public Policy() {
		JsonNode p = read();
		version = p.get("policy_version").asInt();
		wRelevance = dec(p.get("weights").get("relevance"));
		wUrgencyOrAction = dec(p.get("weights").get("urgency_or_actionability"));
		wExplicit = dec(p.get("weights").get("explicit"));
		immediate = dec(p.get("thresholds").get("immediate"));
		digest = dec(p.get("thresholds").get("digest"));
		inbox = dec(p.get("thresholds").get("inbox"));
		lowSignificanceMax = dec(p.get("low_significance").get("max_significance"));
		lowSignificanceCap = dec(p.get("low_significance").get("score_cap"));
		minConfidenceImmediate = dec(p.get("min_confidence_immediate"));
		backfillMaxAgeMinutes = dec(p.get("backfill_max_age_minutes"));
		criticalTypes = p.get("critical").get("event_types").valueStream().map(JsonNode::asString).toList();
		criticalMinUrgency = dec(p.get("critical").get("min_urgency"));
		cooldownMinutes = p.get("cooldown_minutes").asInt();
		JsonNode floors = p.get("relevance_floors");
		floorInboxMinMatch = dec(floors.get("inbox_min_match"));
		floorDigestMinRelevance = dec(floors.get("digest_min_relevance"));
		floorDigestMinExplicit = dec(floors.get("digest_min_explicit"));
		p.get("significance_prior").properties().forEach(e -> significance.put(e.getKey(), dec(e.getValue())));
	}

	public int version() {
		return version;
	}

	public int cooldownMinutes() {
		return cooldownMinutes;
	}

	private static BigDecimal dec(JsonNode n) {
		return new BigDecimal(n.asString(n.toString()));
	}

	private static JsonNode read() {
		try (InputStream in = new ClassPathResource("policy/policy-v1.json").getInputStream()) {
			return JsonMapper.builder().build().readTree(in);
		}
		catch (IOException e) {
			throw new IllegalStateException("missing policy/policy-v1.json", e);
		}
	}
}

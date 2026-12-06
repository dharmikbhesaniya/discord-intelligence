package app.attention;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import app.attention.profile.ProfileService.ChannelChoice;
import tools.jackson.databind.JsonNode;

/** Installs the fixture guild and opts in its five personas with their real settings from guild.json. */
public final class FixtureSetup {

	private FixtureSetup() {
	}

	public static void install(FixtureGuild g, GuildService guilds, EnrollmentService enrollments, ProfileService profiles) {
		guilds.installed(g.guildId, "Acme Engineering (test)");
		guilds.setIntelligenceEnabled(g.guildId, 1, 1, true);
		guilds.setIncludedChannels(g.guildId, 1, 2, g.includedChannels);
		for (String key : g.optedInKeys()) {
			persona(g, key, enrollments, profiles);
		}
	}

	static void persona(FixtureGuild g, String key, EnrollmentService enrollments, ProfileService profiles) {
		long id = g.member(key);
		JsonNode p = g.profile(key);
		Set<String> watched = new LinkedHashSet<>(p.get("topics").propertyNames());
		Set<String> eventTypes = new LinkedHashSet<>(p.get("event_types").valueStream().map(JsonNode::asString).toList());
		JsonNode d = p.get("delivery");
		enrollments.optIn(g.guildId, id, false, watched, eventTypes, Enrollment.DeliveryMode.valueOf(d.get("mode").asString()));
		String quiet = d.get("quiet_hours").isNull() ? "" : d.get("quiet_hours").get(0).asString() + "-" + d.get("quiet_hours").get(1).asString();
		enrollments.setSchedule(g.guildId, id, d.get("digest_time").asString(), quiet, "UTC", d.get("hourly_cap").asString());
		Set<String> muted = new LinkedHashSet<>();
		List<String> always = new ArrayList<>();
		for (JsonNode rule : p.get("rules")) {
			String v = rule.get("value").asString();
			switch (rule.get("kind").asString() + "/" + rule.get("action").asString()) {
				case "TOPIC/NEVER" -> muted.add(v);
				case "KEYWORD/ALWAYS" -> always.add(v);
				default -> throw new IllegalStateException("unhandled fixture rule " + rule);
			}
		}
		profiles.setTopics(g.guildId, id, watched, muted);
		profiles.setKeywords(g.guildId, id, new ArrayList<>(p.get("keywords").valueStream().map(JsonNode::asString).toList()), always);
		List<ChannelChoice> high = new ArrayList<>(), ignore = new ArrayList<>();
		p.get("channels").properties().forEach(e -> {
			long ch = g.channel(e.getKey());
			ChannelChoice c = new ChannelChoice(ch, e.getKey(), g.canView(id, ch));
			switch (e.getValue().asString()) {
				case "HIGH" -> high.add(c);
				case "IGNORE" -> ignore.add(c);
				default -> { }
			}
		});
		profiles.setChannels(g.guildId, id, high, ignore);
	}
}

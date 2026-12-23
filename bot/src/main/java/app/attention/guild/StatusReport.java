package app.attention.guild;

import java.time.Duration;

/** What /admin status shows. Pure data so it can be tested without Discord. */
record StatusReport(String version, long gatewayPingMs, long guildCount, Duration uptime, String guildName,
		boolean intelligenceEnabled, String channels, long optedInMembers, boolean limitedMode, String ai) {

	StatusReport(String version, long gatewayPingMs, long guildCount, Duration uptime, String guildName, boolean intelligenceEnabled,
			String channels, long optedInMembers, boolean limitedMode) {
		this(version, gatewayPingMs, guildCount, uptime, guildName, intelligenceEnabled, channels, optedInMembers, limitedMode, null);
	}

	StatusReport(String version, long gatewayPingMs, long guildCount, Duration uptime, String guildName, boolean intelligenceEnabled,
			String channels, long optedInMembers) {
		this(version, gatewayPingMs, guildCount, uptime, guildName, intelligenceEnabled, channels, optedInMembers, false);
	}

	String format() {
		return """
				**Attention Bot status**
				Server: %s
				Intelligence: %s
				Channels the bot may read: %s
				Members opted in: %d
				Reading mode: %s%s
				Version: %s
				Gateway ping: %d ms
				Connected servers: %d
				Uptime: %s"""
				.formatted(guildName, intelligenceEnabled ? "on" : "off (enable with `/admin setup`)", channels,
						optedInMembers, limitedMode ? "limited — only messages that mention the bot or are shared with *Apps → Track this*"
								: "full (Message Content intent)", ai == null ? "" : "\nAI: " + ai, version, gatewayPingMs, guildCount, human(uptime));
	}

	static String human(Duration d) {
		long days = d.toDays();
		return days > 0 ? "%dd %dh %dm".formatted(days, d.toHoursPart(), d.toMinutesPart())
				: "%dh %dm %ds".formatted(d.toHoursPart(), d.toMinutesPart(), d.toSecondsPart());
	}
}

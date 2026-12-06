package app.attention.guild;

import java.time.Duration;

/** What /admin status shows. Pure data so it can be tested without Discord. */
record StatusReport(String version, long gatewayPingMs, long guildCount, Duration uptime, String guildName,
		boolean intelligenceEnabled, int includedChannels, long optedInMembers, boolean limitedMode) {

	StatusReport(String version, long gatewayPingMs, long guildCount, Duration uptime, String guildName, boolean intelligenceEnabled,
			int includedChannels, long optedInMembers) {
		this(version, gatewayPingMs, guildCount, uptime, guildName, intelligenceEnabled, includedChannels, optedInMembers, false);
	}

	String format() {
		return """
				**Attention Bot status**
				Server: %s
				Intelligence: %s
				Channels the bot may read: %d
				Members opted in: %d
				Reading mode: %s
				Version: %s
				Gateway ping: %d ms
				Connected servers: %d
				Uptime: %s"""
				.formatted(guildName, intelligenceEnabled ? "on" : "off (enable with `/admin setup`)", includedChannels,
						optedInMembers, limitedMode ? "limited — only messages that mention the bot or are shared with *Apps → Track this*"
								: "full (Message Content intent)", version, gatewayPingMs, guildCount, human(uptime));
	}

	static String human(Duration d) {
		long days = d.toDays();
		return days > 0 ? "%dd %dh %dm".formatted(days, d.toHoursPart(), d.toMinutesPart())
				: "%dh %dm %ds".formatted(d.toHoursPart(), d.toMinutesPart(), d.toSecondsPart());
	}
}

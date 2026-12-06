package app.attention.guild;

import java.time.Duration;

/** What /admin status shows. Pure data so it can be tested without Discord. */
record StatusReport(String version, long gatewayPingMs, long guildCount, Duration uptime, String guildName,
		boolean intelligenceEnabled, int includedChannels, long optedInMembers) {

	String format() {
		return """
				**Attention Bot status**
				Server: %s
				Intelligence: %s
				Channels the bot may read: %d
				Members opted in: %d
				Version: %s
				Gateway ping: %d ms
				Connected servers: %d
				Uptime: %s"""
				.formatted(guildName, intelligenceEnabled ? "on" : "off (enable with `/admin setup`)", includedChannels,
						optedInMembers, version, gatewayPingMs, guildCount, human(uptime));
	}

	static String human(Duration d) {
		long days = d.toDays();
		return days > 0 ? "%dd %dh %dm".formatted(days, d.toHoursPart(), d.toMinutesPart())
				: "%dh %dm %ds".formatted(d.toHoursPart(), d.toMinutesPart(), d.toSecondsPart());
	}
}

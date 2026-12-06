package app.attention.guild;

import java.time.Duration;

/** What /admin status shows. Pure data so it can be tested without Discord. */
record StatusReport(String version, long gatewayPingMs, long guildCount, Duration uptime, String guildName) {

	String format() {
		return """
				**Attention Bot status**
				Server: %s
				Version: %s
				Gateway ping: %d ms
				Connected servers: %d
				Uptime: %s
				Intelligence: not set up yet (server setup arrives with `/admin setup`)"""
				.formatted(guildName, version, gatewayPingMs, guildCount, human(uptime));
	}

	static String human(Duration d) {
		long days = d.toDays();
		return days > 0 ? "%dd %dh %dm".formatted(days, d.toHoursPart(), d.toMinutesPart())
				: "%dh %dm %ds".formatted(d.toHoursPart(), d.toMinutesPart(), d.toSecondsPart());
	}
}

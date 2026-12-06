package app.attention.discordadapter;

import net.dv8tion.jda.api.JDA;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/** Readiness (V-OPS-02): UP only while the gateway connection is established. */
class DiscordHealthIndicator implements HealthIndicator {

	private final JDA jda;

	DiscordHealthIndicator(JDA jda) {
		this.jda = jda;
	}

	@Override
	public Health health() {
		JDA.Status status = jda.getStatus();
		Health.Builder builder = status == JDA.Status.CONNECTED ? Health.up() : Health.down();
		return builder.withDetail("status", status.name())
				.withDetail("gatewayPingMs", jda.getGatewayPing())
				.withDetail("guilds", jda.getGuildCache().size())
				.build();
	}
}

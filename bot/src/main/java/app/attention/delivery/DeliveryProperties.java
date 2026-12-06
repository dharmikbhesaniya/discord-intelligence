package app.attention.delivery;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param dispatcherEnabled run the background dispatcher (tests turn it off and call {@code dispatchOnce})
 * @param globalPerSecond   DMs per second for the whole bot; below Discord's 50 requests/s global limit (V-DLV-06)
 * @param perUserSeconds    minimum seconds between two DMs to the same member
 * @param maxAttempts       retries before a delivery is dead-lettered (V-DLV-07)
 * @param concurrency       DMs sent at the same time; Discord rate-limits per channel, and each member's DM is its own
 *                          channel, so parallel sends are fine within the global limit
 */
@ConfigurationProperties("attention.delivery")
public record DeliveryProperties(@DefaultValue("true") boolean dispatcherEnabled, @DefaultValue("30") int globalPerSecond,
		@DefaultValue("5") int perUserSeconds, @DefaultValue("5") int maxAttempts, @DefaultValue("8") int concurrency) {
}

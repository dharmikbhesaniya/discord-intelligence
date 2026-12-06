package app.attention.events;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param allowedWebhookIds webhooks whose messages are processed like members' messages (e.g. CI or monitoring
 *                          alerts, or the synthetic demo feed). All other bots and webhooks are ignored (V-ING-01).
 */
@ConfigurationProperties("attention.ingest")
public record IngestProperties(@DefaultValue List<Long> allowedWebhookIds) {
}

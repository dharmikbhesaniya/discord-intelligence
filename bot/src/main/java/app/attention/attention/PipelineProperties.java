package app.attention.attention;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param async          process on worker lanes (false = in the caller's thread; tests use this for determinism)
 * @param urgentThreads  workers for the urgent lane (P0: urgent words, incidents/security, mentions)
 * @param normalThreads  workers for everything else
 * @param queueCapacity  per lane; when full, the sweeper picks the message up later (as non-urgent)
 * @param closeCallThreads DEV-16: workers that settle AI close calls off the message lanes (0 = in the caller's thread; tests)
 * @param closeCallQueue   waiting close calls; when full, the held members get the rules' outcome at once, without Jev
 */
@ConfigurationProperties("attention.pipeline")
public record PipelineProperties(@DefaultValue("true") boolean async, @DefaultValue("4") int urgentThreads,
		@DefaultValue("8") int normalThreads, @DefaultValue("10000") int queueCapacity,
		@DefaultValue("2") int closeCallThreads, @DefaultValue("200") int closeCallQueue) {
}

package app.attention.understanding;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Creates the AI clients only when configured (P68, P69). Jev is the only decision model; the writer is Claude or ChatGPT.
 * With no keys nothing here exists and the bot runs on rules alone.
 */
@Configuration(proxyBeanMethods = false)
class ModelConfiguration {

	@Bean
	@Conditional(JevConfigured.class)
	DecisionModel jevModel(ModelProperties properties, ModelUsage usage) {
		return new JevModel(properties.jev(), properties.timeout(), usage);
	}

	@Bean
	@Conditional(WriterIsClaude.class)
	WriterGateway claudeWriter(ModelProperties properties, ModelUsage usage) {
		return new AnthropicGateway(properties.claude(), properties.timeout(), usage);
	}

	@Bean
	@Conditional(WriterIsOpenAi.class)
	WriterGateway openAiWriter(ModelProperties properties, ModelUsage usage) {
		return new OpenAiGateway(properties.openai(), usage);
	}

	/** Mirrors {@link ModelProperties#effectiveWriter()}, which isn't bound yet when conditions run. */
	static String writer(Environment env) {
		String w = env.getProperty("attention.model.writer", "auto");
		boolean claude = hasText(env, "attention.model.claude.api-key"), openai = hasText(env, "attention.model.openai.api-key");
		return switch (w) {
			case "auto" -> claude ? "claude" : openai ? "openai" : "none";
			case "claude" -> claude ? "claude" : "none";
			case "openai" -> openai ? "openai" : "none";
			default -> "none";
		};
	}

	private static boolean hasText(Environment env, String key) {
		String v = env.getProperty(key);
		return v != null && !v.isBlank();
	}

	/** Mirrors {@link ModelProperties#decisionsEnabled()}. */
	static final class JevConfigured implements Condition {
		@Override
		public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
			Environment env = context.getEnvironment();
			return !"none".equals(env.getProperty("attention.model.decision", "auto")) && hasText(env, "attention.model.jev.api-key");
		}
	}

	static final class WriterIsClaude implements Condition {
		@Override
		public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
			return "claude".equals(writer(context.getEnvironment()));
		}
	}

	static final class WriterIsOpenAi implements Condition {
		@Override
		public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
			return "openai".equals(writer(context.getEnvironment()));
		}
	}
}

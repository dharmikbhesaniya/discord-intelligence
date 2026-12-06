package app.attention.understanding;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Creates the Jev client only when {@code attention.model.provider=jev}. */
@Configuration(proxyBeanMethods = false)
class ModelConfiguration {

	@Bean
	@ConditionalOnProperty(name = "attention.model.provider", havingValue = "jev")
	DecisionModel jevModel(ModelProperties properties) {
		return new JevModel(properties.jev(), properties.timeout());
	}
}

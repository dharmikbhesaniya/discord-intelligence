package app.attention;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** Full application against a real database, without connecting to Discord. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = { "attention.discord.enabled=false", "attention.pipeline.async=false",
		"attention.pipeline.close-call-threads=0",
		"attention.delivery.dispatcher-enabled=false",
		// Never call a real AI service from tests, even if a key is set in the shell; tests that need a model add a fake.
		"attention.model.claude.api-key=", "attention.model.jev.api-key=", "attention.model.openai.api-key=",
		"attention.security.content-key=" + IntegrationTest.TEST_CONTENT_KEY })
@Import(TestcontainersConfiguration.class)
public @interface IntegrationTest {

	/** Fixed test-only key (32 bytes of 0x2A). Never used outside tests. */
	String TEST_CONTENT_KEY = "KioqKioqKioqKioqKioqKioqKioqKioqKioqKioqKio=";
}

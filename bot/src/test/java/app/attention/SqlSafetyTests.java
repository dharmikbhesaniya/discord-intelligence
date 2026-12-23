package app.attention;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * SQL injection guard: application code may reach the database only through Spring Data repositories, whose queries are
 * annotation constants or derived method names with bound parameters. Java allows only compile-time constants in
 * annotations, so no input can become part of a query. This test fails the build if code that can run a built SQL string
 * comes back.
 */
class SqlSafetyTests {

	private static final Path MAIN = Path.of("src/main/java");

	/** APIs that execute a SQL or JPQL string built at run time. */
	private static final List<String> FORBIDDEN = List.of("JdbcClient", "JdbcTemplate", "NamedParameterJdbcTemplate",
			"java.sql.Statement", "createStatement(", "prepareStatement(", "createQuery(", "createNativeQuery(",
			"createMutationQuery(", "createSelectionQuery(", "nativeQuery(");

	/** SpEL in a query (#{...}) is evaluated at run time; not allowed. */
	private static final Pattern SPEL_IN_QUERY = Pattern.compile("@Query\\([^)]*#\\{", Pattern.DOTALL);

	@Test
	void noApplicationCodeRunsABuiltSqlString() throws IOException {
		List<String> found = new ArrayList<>();
		for (Path file : javaFiles()) {
			List<String> lines = Files.readAllLines(file);
			for (int i = 0; i < lines.size(); i++) {
				String line = lines.get(i);
				for (String api : FORBIDDEN) {
					if (line.contains(api)) {
						found.add(MAIN.relativize(file) + ":" + (i + 1) + " uses " + api);
					}
				}
			}
		}
		assertThat(found).as("only Spring Data repositories may touch the database").isEmpty();
	}

	@Test
	void noQueryUsesSpel() throws IOException {
		List<String> found = new ArrayList<>();
		for (Path file : javaFiles()) {
			Matcher m = SPEL_IN_QUERY.matcher(Files.readString(file));
			while (m.find()) {
				found.add(MAIN.relativize(file).toString());
			}
		}
		assertThat(found).isEmpty();
	}

	@Test
	void theGuardSeesTheRepositories() throws IOException {
		long repositories = javaFiles().stream().filter(f -> f.getFileName().toString().endsWith("Repository.java")).count();
		assertThat(repositories).as("the scan must look at the real sources").isGreaterThan(5);
	}

	private static List<Path> javaFiles() throws IOException {
		try (Stream<Path> s = Files.walk(MAIN)) {
			return s.filter(p -> p.toString().endsWith(".java")).toList();
		}
	}
}

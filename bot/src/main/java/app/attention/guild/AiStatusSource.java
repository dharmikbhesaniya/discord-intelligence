package app.attention.guild;

/**
 * DEV-17: one line saying whether each configured AI service really works ("Jev (jev-1.16.0): key rejected (HTTP 401) — the
 * rules decide alone · ChatGPT (gpt-6-luna): working"). Implemented by the understanding module; shown in /admin status and
 * the web admin page. Never contains a key.
 */
public interface AiStatusSource {

	String summary();
}

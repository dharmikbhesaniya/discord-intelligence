package app.attention.discordadapter;

/**
 * A validation failure the user can fix. The router shows the message privately (ephemeral)
 * instead of a generic error. Keep messages short, specific and free of internal details.
 */
public class UserError extends RuntimeException {

	public UserError(String message) {
		super(message);
	}
}

package app.attention.authorization;

/** Result of an access check. Anything but ALLOWED means "do not tell this member" (fail closed, V-AUTH-04). */
public enum Access {
	ALLOWED, DENIED, UNKNOWN;

	public boolean allowed() {
		return this == ALLOWED;
	}
}

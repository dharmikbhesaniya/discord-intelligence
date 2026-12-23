package app.attention.authorization;

import java.util.Map;

/**
 * The servers, people, channels and roles of the local demo ({@code --spring.profiles.active=demo}). One list, shared by
 * the demo permission matrix ({@code DemoMemberAccess}) and the demo web directory ({@code DemoWebEnvironment}). All ids
 * are fake.
 */
public final class DemoIds {

	public static final long ACME_GUILD = 900_001L;
	public static final long DESIGN_GUILD = 900_002L;

	public static final long OWNER_ID = 1001L;
	public static final long MEMBER_ID = 1002L;
	public static final long NEW_USER_ID = 1003L;

	public static final long CH_GENERAL = 910_001L;
	public static final long CH_INCIDENTS = 910_002L;
	public static final long CH_DEPLOYMENTS = 910_003L;
	public static final long CH_EXEC_PRIVATE = 910_004L;
	public static final long CH_RESTRICTED = 910_005L;

	public static final long CH_DESIGN = 911_001L;
	public static final long CH_ROADMAP = 911_002L;
	public static final long CH_ANNOUNCE = 911_003L;

	public static final long ROLE_BACKEND = 920_001L;
	public static final long ROLE_QA = 920_002L;
	public static final long ROLE_LEADERSHIP = 920_003L;

	public static final Map<Long, String> CHANNEL_NAMES = Map.of(
			CH_GENERAL, "general",
			CH_INCIDENTS, "incidents",
			CH_DEPLOYMENTS, "deployments",
			CH_EXEC_PRIVATE, "exec-private",
			CH_RESTRICTED, "restricted-audit",
			CH_DESIGN, "design-critique",
			CH_ROADMAP, "product-roadmap",
			CH_ANNOUNCE, "announcements");

	private DemoIds() {
	}

	/** The demo name of a demo channel. */
	public static String channelName(long channelId) {
		return CHANNEL_NAMES.get(channelId);
	}
}

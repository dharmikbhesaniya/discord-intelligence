package app.attention.web;

import java.util.List;
import java.util.Map;

import app.attention.web.AdminDtos.*;
import app.attention.web.CommonDtos.*;
import app.attention.web.InboxDtos.*;
import app.attention.web.MemberDtos.*;
import app.attention.web.WebSessionService.WebSession;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Authenticated REST API for server discovery, personal member settings, and server-owner policy management. */
@RestController
@RequestMapping("/api")
class DashboardController {

	record ForgetResponse(int deleted) {
	}

	record MessageResponse(String message) {
	}

	private final WebSessionService sessions;
	private final MemberDashboardService members;
	private final MemberSettingsService settings;
	private final MemberInboxService memberInbox;
	private final AdminDashboardService admins;

	DashboardController(WebSessionService sessions, MemberDashboardService members, MemberSettingsService settings,
			MemberInboxService memberInbox, AdminDashboardService admins) {
		this.sessions = sessions;
		this.members = members;
		this.settings = settings;
		this.memberInbox = memberInbox;
		this.admins = admins;
	}

	@GetMapping("/servers")
	ServerListResponse listServers(HttpServletRequest request) {
		WebSession session = sessions.requireSession(request);
		return members.listServers(session);
	}

	// ------------------------------------------------------------------ DEV-25: across the member's servers

	@GetMapping("/me/inbox")
	EverywhereResponse everywhere(@RequestParam(required = false) String server, @RequestParam(required = false) String kind,
			@RequestParam(required = false) String outcome, @RequestParam(defaultValue = "7") int days,
			@RequestParam(defaultValue = "0") int page, @RequestParam(required = false) String q,
			@RequestParam(required = false) String topic, @RequestParam(defaultValue = "false") boolean saved, HttpServletRequest request) {
		WebSession session = sessions.requireSession(request);
		return memberInbox.everywhere(session, server, kind, outcome, days, page, q, topic, saved);
	}

	@PutMapping("/me/saved/{guildId}/{messageId}")
	ResponseEntity<Void> saveItem(@PathVariable String guildId, @PathVariable String messageId, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		memberInbox.saveItem(session, guild(guildId), WebAccessGuard.parseSnowflake(messageId, "Message"), true);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/me/saved/{guildId}/{messageId}")
	ResponseEntity<Void> unsaveItem(@PathVariable String guildId, @PathVariable String messageId, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		memberInbox.saveItem(session, guild(guildId), WebAccessGuard.parseSnowflake(messageId, "Message"), false);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/me/preferences")
	PreferencesDto savePreferences(@RequestBody PreferencesRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return members.savePreferences(session, body);
	}

	@GetMapping("/me/follow-ups")
	FollowUpsResponse followUps(@RequestParam(defaultValue = "false") boolean all, HttpServletRequest request) {
		WebSession session = sessions.requireSession(request);
		return memberInbox.followUps(session, all);
	}

	@PutMapping("/me/follow-ups/{guildId}/{messageId}")
	ResponseEntity<Void> setFollowUpState(@PathVariable String guildId, @PathVariable String messageId, @RequestBody FollowUpStateRequest body,
			HttpServletRequest request) {
		WebSession session = requireMutation(request);
		memberInbox.setFollowUpState(session, guild(guildId), WebAccessGuard.parseSnowflake(messageId, "Message"), body);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/me/reminders/{guildId}/{messageId}")
	Map<String, String> setReminder(@PathVariable String guildId, @PathVariable String messageId, @RequestBody ReminderRequest body,
			HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return Map.of("at", memberInbox.setReminder(session, guild(guildId), WebAccessGuard.parseSnowflake(messageId, "Message"), body));
	}

	@DeleteMapping("/me/reminders/{guildId}/{messageId}")
	ResponseEntity<Void> cancelReminder(@PathVariable String guildId, @PathVariable String messageId, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		memberInbox.cancelReminder(session, guild(guildId), WebAccessGuard.parseSnowflake(messageId, "Message"));
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/servers/{guildId}/member/rules/{ruleId}/snooze")
	Map<String, String> snoozeRule(@PathVariable String guildId, @PathVariable String ruleId, @RequestBody SnoozeRequest body,
			HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.snoozeRule(session, guild(guildId), ruleId, body);
	}

	@PostMapping("/servers/{guildId}/member/temporary")
	List<TemporaryInterestDto> addTemporary(@PathVariable String guildId, @RequestBody TemporaryRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.addTemporary(session, guild(guildId), body);
	}

	@DeleteMapping("/servers/{guildId}/member/temporary/{id}")
	List<TemporaryInterestDto> removeTemporary(@PathVariable String guildId, @PathVariable String id, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.removeTemporary(session, guild(guildId), id);
	}

	// ------------------------------------------------------------------ member workspace

	@GetMapping("/servers/{guildId}/member")
	MemberWorkspaceResponse memberWorkspace(@PathVariable String guildId, HttpServletRequest request) {
		WebSession session = sessions.requireSession(request);
		return members.workspace(session, guild(guildId));
	}

	@PostMapping("/servers/{guildId}/member/opt-in")
	EnrollmentDto optIn(@PathVariable String guildId, @RequestBody OptInRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return members.optIn(session, guild(guildId), body);
	}

	@PostMapping("/servers/{guildId}/member/pause")
	EnrollmentDto pause(@PathVariable String guildId, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return members.pause(session, guild(guildId));
	}

	@PostMapping("/servers/{guildId}/member/resume")
	EnrollmentDto resume(@PathVariable String guildId, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return members.resume(session, guild(guildId));
	}

	@DeleteMapping("/servers/{guildId}/member/data")
	ForgetResponse forget(@PathVariable String guildId, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return new ForgetResponse(members.forget(session, guild(guildId)));
	}

	@PutMapping("/servers/{guildId}/member/topics")
	TopicSaveResponse saveTopics(@PathVariable String guildId, @RequestBody TopicsRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.saveTopics(session, guild(guildId), body);
	}

	@PutMapping("/servers/{guildId}/member/keywords")
	ProfileDto saveKeywords(@PathVariable String guildId, @RequestBody KeywordsRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.saveKeywords(session, guild(guildId), body);
	}

	@PutMapping("/servers/{guildId}/member/channels")
	ProfileDto saveChannels(@PathVariable String guildId, @RequestBody ChannelsRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.saveChannels(session, guild(guildId), body);
	}

	@PutMapping("/servers/{guildId}/member/events")
	ProfileDto saveEvents(@PathVariable String guildId, @RequestBody EventsRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.saveEvents(session, guild(guildId), body);
	}

	@PostMapping("/servers/{guildId}/member/custom-kinds/presets/{key}")
	ProfileDto addPresetKind(@PathVariable String guildId, @PathVariable String key, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.addPresetKind(session, guild(guildId), key);
	}

	@PostMapping("/servers/{guildId}/member/custom-kinds")
	ProfileDto addCustomKind(@PathVariable String guildId, @RequestBody AddCustomKindRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.addCustomKind(session, guild(guildId), body);
	}

	@DeleteMapping("/servers/{guildId}/member/custom-kinds/{kindId}")
	ProfileDto removeCustomKind(@PathVariable String guildId, @PathVariable String kindId, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.removeCustomKind(session, guild(guildId), kindId);
	}

	@PutMapping("/servers/{guildId}/member/notifications")
	EnrollmentDto saveNotifications(@PathVariable String guildId, @RequestBody NotificationsRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.saveNotifications(session, guild(guildId), body);
	}

	@PostMapping("/servers/{guildId}/member/rules")
	CustomRuleDto addRule(@PathVariable String guildId, @RequestBody CustomRuleRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.addRule(session, guild(guildId), body);
	}

	@PostMapping("/servers/{guildId}/member/rules/propose")
	CustomRuleDto proposeRule(@PathVariable String guildId, @RequestBody ProposeRuleRequest body, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return settings.proposeRule(session, guild(guildId), body);
	}

	@DeleteMapping("/servers/{guildId}/member/rules/{ruleId}")
	ResponseEntity<Void> removeRule(@PathVariable String guildId, @PathVariable String ruleId, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		settings.removeRule(session, guild(guildId), ruleId);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/servers/{guildId}/member/inbox")
	InboxPageResponse inbox(@PathVariable String guildId, @RequestParam(defaultValue = "0") int page, HttpServletRequest request) {
		WebSession session = sessions.requireSession(request);
		return memberInbox.inboxPage(session, guild(guildId), page);
	}

	@PostMapping("/servers/{guildId}/member/inbox/{decisionId}/feedback")
	FeedbackResultDto submitFeedback(
			@PathVariable String guildId,
			@PathVariable String decisionId,
			@RequestBody FeedbackRequest body,
			HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return memberInbox.submitFeedback(session, guild(guildId), decisionId, body);
	}

	@PostMapping("/servers/{guildId}/member/inbox/{decisionId}/undo-feedback")
	MessageResponse undoFeedback(@PathVariable String guildId, @PathVariable String decisionId, HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return new MessageResponse(memberInbox.undoFeedbackSuggestion(session, guild(guildId), decisionId));
	}

	@PostMapping("/servers/{guildId}/member/inbox/{decisionId}/apply-feedback")
	MessageResponse applyFeedback(
			@PathVariable String guildId,
			@PathVariable String decisionId,
			@RequestBody ApplyFeedbackRequest body,
			HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return new MessageResponse(memberInbox.applyFeedbackSuggestion(session, guild(guildId), decisionId, body));
	}

	// ------------------------------------------------------------------ server owner / admin workspace

	@GetMapping("/servers/{guildId}/admin")
	AdminWorkspaceResponse adminWorkspace(@PathVariable String guildId, HttpServletRequest request) {
		WebSession session = sessions.requireSession(request);
		return admins.workspace(session, guild(guildId));
	}

	@PutMapping("/servers/{guildId}/admin/policy")
	AdminWorkspaceResponse updateAdminPolicy(
			@PathVariable String guildId,
			@RequestBody UpdateAdminPolicyRequest body,
			HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return admins.updatePolicy(session, guild(guildId), body);
	}

	@PutMapping("/servers/{guildId}/admin/topics/{topicId}")
	List<ServerTopicDto> upsertServerTopic(
			@PathVariable String guildId,
			@PathVariable String topicId,
			@RequestBody UpsertServerTopicRequest body,
			HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return admins.upsertTopic(session, guild(guildId), topicId, body);
	}

	@DeleteMapping("/servers/{guildId}/admin/topics/{topicId}")
	List<ServerTopicDto> removeServerTopic(
			@PathVariable String guildId,
			@PathVariable String topicId,
			HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return admins.removeTopic(session, guild(guildId), topicId);
	}

	@PostMapping("/servers/{guildId}/admin/shares")
	List<ShareDto> addShare(
			@PathVariable String guildId,
			@RequestBody AddShareRequest body,
			HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return admins.addShare(session, guild(guildId), body);
	}

	@DeleteMapping("/servers/{guildId}/admin/shares/{channelId}/{roleId}")
	List<ShareDto> removeShare(
			@PathVariable String guildId,
			@PathVariable String channelId,
			@PathVariable String roleId,
			HttpServletRequest request) {
		WebSession session = requireMutation(request);
		return admins.removeShare(session, guild(guildId), channelId, roleId);
	}

	private WebSession requireMutation(HttpServletRequest request) {
		sessions.requireCsrfHeader(request);
		return sessions.requireSession(request);
	}

	private static long guild(String rawGuildId) {
		return WebAccessGuard.parseSnowflake(rawGuildId, "Server");
	}
}

package app.attention.delivery;

import java.util.List;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** DMs through JDA's REST client (which handles Discord's per-route rate limits). Never pings anyone (V-DLV-05). */
@Component
class JdaDmSender implements DmSender {

	private final ObjectProvider<JDA> jda;

	JdaDmSender(ObjectProvider<JDA> jda) {
		this.jda = jda;
	}

	@Override
	public SendResult send(long userId, DmMessage message) {
		JDA api = jda.getIfAvailable();
		if (api == null || api.getStatus() != JDA.Status.CONNECTED) {
			return new SendResult.Retryable("not connected to Discord");
		}
		try {
			var data = new MessageCreateBuilder().setContent(message.text())
					.setAllowedMentions(List.<Message.MentionType>of())
					.setComponents(ActionRow.of(java.util.stream.Stream.concat(
							message.jumpUrl() == null ? java.util.stream.Stream.<Button>empty()       // shared alerts: no link to a hidden channel
									: java.util.stream.Stream.of(Button.link(message.jumpUrl(), "Open message")),
							message.actions().stream().map(a -> Button.secondary(a.customId(), a.label()))).toList()))
					.build();
			Message sent = api.retrieveUserById(userId).flatMap(u -> u.openPrivateChannel()).flatMap(ch -> ch.sendMessage(data)).complete();
			return new SendResult.Sent(sent.getIdLong());
		}
		catch (ErrorResponseException e) {
			if (e.getErrorResponse() == ErrorResponse.CANNOT_SEND_TO_USER) {
				return new SendResult.DmClosed();
			}
			if (e.getErrorResponse() == ErrorResponse.UNKNOWN_USER) {
				return new SendResult.Fatal(e.getErrorResponse().name());
			}
			return new SendResult.Retryable(e.getErrorResponse().name());
		}
		catch (IllegalArgumentException e) {
			// DEV-20: JDA refused the message before sending (e.g. over 2,000 characters); retrying would fail the same way.
			return new SendResult.Fatal("INVALID_MESSAGE");
		}
		catch (RuntimeException e) {
			return new SendResult.Retryable(e.getClass().getSimpleName());
		}
	}
}

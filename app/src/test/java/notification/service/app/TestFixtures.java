package notification.service.app;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.http.DefaultFullHttpRequest;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpVersion;
import java.nio.charset.StandardCharsets;
import java.util.List;
import notification.service.app.model.EmailRequest;
import notification.service.app.model.EmailRequestAttachment;
import notification.service.app.model.EmailRequestRecipients;

public final class TestFixtures {
  public static final String VALID_EMAIL_JSON =
      """
      {
        "subject": "Subject",
        "htmlBody": "<p>Hi</p>",
        "recipients": {"to": ["to1@example.com", "to2@example.com"], "cc": ["cc@example.com"]}
      }
      """;

  private TestFixtures() {}

  public static FullHttpRequest request(HttpMethod method, String uri, String body) {
    return new DefaultFullHttpRequest(
        HttpVersion.HTTP_1_1,
        method,
        uri,
        // not copiedBuffer, which returns a shared buffer that is never released for empty content
        Unpooled.buffer().writeBytes((body == null ? "" : body).getBytes(StandardCharsets.UTF_8)));
  }

  public static EmailRequest emailRequest(
      String htmlBody,
      String textBody,
      String fromName,
      List<String> cc,
      List<String> bcc,
      List<EmailRequestAttachment> attachments) {
    return new EmailRequest(
        "Subject",
        htmlBody,
        textBody,
        fromName,
        new EmailRequestRecipients(List.of("to1@example.com", "to2@example.com"), cc, bcc),
        attachments);
  }
}

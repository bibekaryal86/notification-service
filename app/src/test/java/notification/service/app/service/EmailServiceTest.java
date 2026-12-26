package notification.service.app.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMultipart;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import notification.service.app.TestFixtures;
import notification.service.app.model.EmailRequest;
import notification.service.app.model.EmailRequestAttachment;
import notification.service.app.model.EmailRequestRecipients;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

class EmailServiceTest {
  private final EmailService emailService =
      new EmailService("sender@example.com", Session.getInstance(new Properties()));

  /** Sends with the SMTP transport stubbed out and returns the message that would be delivered. */
  private Message send(EmailRequest request) throws MessagingException {
    try (MockedStatic<Transport> transport = mockStatic(Transport.class)) {
      emailService.sendEmail(request);
      ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
      transport.verify(() -> Transport.send(captor.capture()));
      captor.getValue().saveChanges();
      return captor.getValue();
    }
  }

  @Test
  void setsHeadersAndAllRecipientTypes() throws Exception {
    Message message =
        send(
            TestFixtures.emailRequest(
                null,
                "text",
                "Sender Name",
                List.of("cc@example.com"),
                List.of("bcc@example.com"),
                null));

    InternetAddress from = (InternetAddress) message.getFrom()[0];
    assertEquals("sender@example.com", from.getAddress());
    assertEquals("Sender Name", from.getPersonal());
    assertEquals("Subject", message.getSubject());
    assertArrayEquals(
        InternetAddress.parse("to1@example.com,to2@example.com"),
        message.getRecipients(Message.RecipientType.TO));
    assertArrayEquals(
        InternetAddress.parse("cc@example.com"), message.getRecipients(Message.RecipientType.CC));
    assertArrayEquals(
        InternetAddress.parse("bcc@example.com"), message.getRecipients(Message.RecipientType.BCC));
  }

  @Test
  void omitsOptionalFieldsWhenAbsent() throws Exception {
    Message message = send(TestFixtures.emailRequest(null, "text", null, null, null, null));

    assertNull(((InternetAddress) message.getFrom()[0]).getPersonal());
    assertNull(message.getRecipients(Message.RecipientType.CC));
    assertNull(message.getRecipients(Message.RecipientType.BCC));
    assertEquals(1, ((MimeMultipart) message.getContent()).getCount());
  }

  @Test
  void includesTextAndHtmlBodies() throws Exception {
    Message message = send(TestFixtures.emailRequest("<p>Hi</p>", "Hi", null, null, null, null));

    MimeMultipart multipart = (MimeMultipart) message.getContent();
    assertEquals(2, multipart.getCount());
    assertTrue(multipart.getBodyPart(0).isMimeType("text/plain"));
    assertEquals("Hi", multipart.getBodyPart(0).getContent());
    assertTrue(multipart.getBodyPart(1).isMimeType("text/html"));
    assertEquals("<p>Hi</p>", multipart.getBodyPart(1).getContent());
  }

  @Test
  void decodesBinaryAndTextAttachments() throws Exception {
    byte[] binary = {0, 1, 2, (byte) 0xFF};
    String text = "a,b\n1,2";
    Message message =
        send(
            TestFixtures.emailRequest(
                null,
                "text",
                null,
                null,
                null,
                List.of(
                    new EmailRequestAttachment(
                        "doc.pdf", Base64.getEncoder().encodeToString(binary), "application/pdf"),
                    new EmailRequestAttachment(
                        "data.txt",
                        Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)),
                        "text/plain"))));

    MimeMultipart multipart = (MimeMultipart) message.getContent();
    assertEquals(3, multipart.getCount());

    Part pdf = multipart.getBodyPart(1);
    assertEquals("doc.pdf", pdf.getFileName());
    assertEquals(Part.ATTACHMENT, pdf.getDisposition());
    assertTrue(pdf.isMimeType("application/pdf"));
    assertArrayEquals(binary, (byte[]) pdf.getContent());

    Part txt = multipart.getBodyPart(2);
    assertEquals("data.txt", txt.getFileName());
    assertEquals(Part.ATTACHMENT, txt.getDisposition());
    assertEquals(text, txt.getContent());
  }

  @Test
  void doesNotSendWhenRecipientIsInvalid() {
    EmailRequest request =
        new EmailRequest(
            "Subject",
            null,
            "text",
            null,
            new EmailRequestRecipients(List.of("not an address"), null, null),
            null);

    try (MockedStatic<Transport> transport = mockStatic(Transport.class)) {
      assertThrows(AddressException.class, () -> emailService.sendEmail(request));
      transport.verifyNoInteractions();
    }
  }

  @Test
  void propagatesTransportFailure() {
    try (MockedStatic<Transport> transport = mockStatic(Transport.class)) {
      transport
          .when(() -> Transport.send(any(Message.class)))
          .thenThrow(new MessagingException("smtp down"));

      assertThrows(
          MessagingException.class,
          () ->
              emailService.sendEmail(
                  TestFixtures.emailRequest(null, "text", null, null, null, null)));
    }
  }
}

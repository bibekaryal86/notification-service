package notification.service.app.service;

import io.github.bibekaryal86.shdsvc.helpers.CommonUtilities;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import notification.service.app.model.EmailRequest;
import notification.service.app.model.EmailRequestAttachment;

public class EmailService {
  private final Session mailSession;
  private final String smtpEmail;

  public EmailService(final String smtpEmail, final Session mailSession) {
    this.smtpEmail = smtpEmail;
    this.mailSession = mailSession;
  }

  public void sendEmail(final EmailRequest emailRequest) throws MessagingException {
    final MimeMessage message = new MimeMessage(mailSession);

    // Set From address
    if (!CommonUtilities.isEmpty(this.smtpEmail)) {
      if (!CommonUtilities.isEmpty(emailRequest.emailFromName())) {
        try {
          message.setFrom(
              new InternetAddress(
                  this.smtpEmail, emailRequest.emailFromName(), StandardCharsets.UTF_8.name()));
        } catch (UnsupportedEncodingException ignored) {
          message.setFrom(new InternetAddress(this.smtpEmail));
        }
      } else {
        message.setFrom(new InternetAddress(this.smtpEmail));
      }
    }

    // Set recipients
    for (final String emailTo : emailRequest.recipients().emailTo()) {
      message.addRecipient(Message.RecipientType.TO, new InternetAddress(emailTo));
    }

    if (!CommonUtilities.isEmpty(emailRequest.recipients().emailCc())) {
      for (final String emailCc : emailRequest.recipients().emailCc()) {
        message.addRecipient(Message.RecipientType.CC, new InternetAddress(emailCc));
      }
    }

    if (!CommonUtilities.isEmpty(emailRequest.recipients().emailBcc())) {
      for (final String emailBcc : emailRequest.recipients().emailBcc()) {
        message.addRecipient(Message.RecipientType.BCC, new InternetAddress(emailBcc));
      }
    }

    // Set subject
    message.setSubject(emailRequest.subject());

    // Create multipart message
    final Multipart multipart = new MimeMultipart();

    // Text body
    if (!CommonUtilities.isEmpty(emailRequest.textBody())) {
      final MimeBodyPart textPart = new MimeBodyPart();
      textPart.setText(emailRequest.textBody());
      multipart.addBodyPart(textPart);
    }

    // HTML body
    if (!CommonUtilities.isEmpty(emailRequest.htmlBody())) {
      MimeBodyPart htmlPart = new MimeBodyPart();
      htmlPart.setContent(emailRequest.htmlBody(), "text/html; charset=utf-8");
      multipart.addBodyPart(htmlPart);
    }

    // Attachments
    if (!CommonUtilities.isEmpty(emailRequest.attachments())) {
      for (EmailRequestAttachment attachment : emailRequest.attachments()) {
        MimeBodyPart attachmentPart = new MimeBodyPart();
        byte[] content = Base64.getDecoder().decode(attachment.content());

        attachmentPart.setFileName(attachment.filename());
        attachmentPart.setContent(content, attachment.mimeType());
        attachmentPart.setDisposition(Part.ATTACHMENT);

        // For text files, handle differently
        if (attachment.mimeType().startsWith("text/")) {
          String textContent = new String(content, StandardCharsets.UTF_8);
          attachmentPart.setText(textContent);
          attachmentPart.setFileName(attachment.filename());
        }
        multipart.addBodyPart(attachmentPart);
      }
    }

    message.setContent(multipart);

    // Send email
    Transport.send(message);
  }
}

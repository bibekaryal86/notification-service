package notification.service.app.model;

import java.util.List;

public record EmailRequest(
    String subject,
    String htmlBody,
    String textBody,
    String emailFromName,
    EmailRequestRecipients recipients,
    List<EmailRequestAttachment> attachments) {}

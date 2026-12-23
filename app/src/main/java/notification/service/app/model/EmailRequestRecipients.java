package notification.service.app.model;

import java.util.List;

public record EmailRequestRecipients(
    List<String> emailTo, List<String> emailCc, List<String> emailBcc) {}

package notification.service.app.model;

import java.util.List;

public record EmailRequestRecipients(List<String> to, List<String> cc, List<String> bcc) {}

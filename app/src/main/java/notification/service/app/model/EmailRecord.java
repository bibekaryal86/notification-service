package notification.service.app.model;

import java.time.Instant;
import org.bson.codecs.pojo.annotations.BsonId;

public record EmailRecord(
    @BsonId String emailRequestId,
    String subject,
    boolean hasHtmlBody,
    boolean hasTextBody,
    boolean hasAttachments,
    String emailFrom,
    String emailTo,
    String emailCc,
    String emailBcc,
    Instant receivedAt,
    Instant sentAt,
    String errorMessage) {}

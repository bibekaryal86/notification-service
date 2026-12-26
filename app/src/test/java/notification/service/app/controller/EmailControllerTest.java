package notification.service.app.controller;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.mail.MessagingException;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import notification.service.app.TestFixtures;
import notification.service.app.model.EmailRequest;
import notification.service.app.repository.EmailRepository;
import notification.service.app.service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

/** Covers delivery tracking; HTTP behavior is covered by NettyPipelineTest. */
class EmailControllerTest {
  private static final EmailRequest REQUEST =
      TestFixtures.emailRequest(null, "text", null, null, null, null);

  private final EmailService emailService = mock(EmailService.class);
  private final EmailRepository emailRepository = mock(EmailRepository.class);
  private final EmailController controller = new EmailController(emailService, emailRepository);
  private final AtomicBoolean markedSent = new AtomicBoolean();
  private final AtomicBoolean markedFailed = new AtomicBoolean();

  @BeforeEach
  void setUp() {
    // track subscription, since building an update Mono does not execute it
    when(emailRepository.update(eq("id-1"), any(Instant.class), eq("")))
        .thenReturn(Mono.fromRunnable(() -> markedSent.set(true)));
    when(emailRepository.update(eq("id-1"), isNull(), contains("smtp down")))
        .thenReturn(Mono.fromRunnable(() -> markedFailed.set(true)));
  }

  @Test
  void marksRecordSentAfterDelivery() throws Exception {
    controller.sendEmailAsync(REQUEST, "id-1", "ctx").block();

    verify(emailService).sendEmail(REQUEST);
    assertTrue(markedSent.get());
    assertFalse(markedFailed.get());
  }

  @Test
  void recordsErrorWhenDeliveryFails() throws Exception {
    doThrow(new MessagingException("smtp down")).when(emailService).sendEmail(REQUEST);

    controller.sendEmailAsync(REQUEST, "id-1", "ctx").block();

    assertFalse(markedSent.get());
    assertTrue(markedFailed.get());
  }

  @Test
  void swallowsFailureToRecordDeliveryError() throws Exception {
    doThrow(new MessagingException("smtp down")).when(emailService).sendEmail(REQUEST);
    AtomicBoolean attempted = new AtomicBoolean();
    when(emailRepository.update(eq("id-1"), isNull(), contains("smtp down")))
        .thenReturn(
            Mono.<Void>error(new IllegalStateException("db down"))
                .doOnSubscribe(s -> attempted.set(true)));

    controller.sendEmailAsync(REQUEST, "id-1", "ctx").block();

    assertTrue(attempted.get());
  }
}

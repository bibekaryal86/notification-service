package notification.service.app.controller;

import io.github.bibekaryal86.shdsvc.helpers.CommonUtilities;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import jakarta.mail.MessagingException;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.UUID;
import notification.service.app.model.EmailRecord;
import notification.service.app.model.EmailRequest;
import notification.service.app.repository.EmailRepository;
import notification.service.app.service.EmailService;
import notification.service.app.util.Constants;
import notification.service.app.util.ServerUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

public class EmailController {
  private static final Logger log = LoggerFactory.getLogger(EmailController.class);

  private final EmailService emailService;
  private final EmailRepository emailRepository;

  public EmailController(final EmailService emailService, final EmailRepository emailRepository) {
    this.emailService = emailService;
    this.emailRepository = emailRepository;
  }

  public void handleRequest(
      final ChannelHandlerContext ctx,
      final FullHttpRequest fullHttpRequest,
      final String requestUriLessParams,
      final HttpMethod httpMethod) {

    switch (requestUriLessParams) {
      case Constants.SEND_EMAIL -> {
        if (httpMethod.equals(HttpMethod.POST)) {
          handleSendEmailRequest(ctx, fullHttpRequest);
        } else {
          ServerUtils.sendResponseMethodNotAllowed(ctx);
        }
      }
      case Constants.FIND_EMAIL -> {
        if (httpMethod.equals(HttpMethod.GET)) {
          handleFindEmailRequest(ctx, fullHttpRequest);
        } else {
          ServerUtils.sendResponseMethodNotAllowed(ctx);
        }
      }
      case null, default ->
          ServerUtils.sendResponse(
              ctx, "EmailController Mapping Not Found...", HttpResponseStatus.NOT_FOUND);
    }
  }

  private void handleSendEmailRequest(
      final ChannelHandlerContext ctx, final FullHttpRequest fullHttpRequest) {

    final EmailRequest emailRequest =
        ServerUtils.getRequestBody(fullHttpRequest, EmailRequest.class);

    if (!validateEmailRequest(emailRequest)) {
      log.error("EmailRequest not found or invalid: EmailRequest=[{}]", emailRequest);

      ServerUtils.sendResponse(
          ctx, "EmailRequest not found or invalid...", HttpResponseStatus.BAD_REQUEST);
      return;
    }

    final EmailRecord emailRecord = createEmailRecordEntity(emailRequest);
    final String emailRequestId = emailRecord.emailRequestId();

    emailRepository
        .save(emailRecord)
        .subscribe(
            savedRecord -> {
              ServerUtils.sendResponse(
                  ctx,
                  null,
                  HttpResponseStatus.ACCEPTED,
                  String.format(Constants.SIMPLE_JSON_RESPONSE, "emailRequestId", emailRequestId));

              sendEmailAsync(emailRequest, emailRequestId)
                  .subscribe(
                      unused -> {},
                      error ->
                          log.error(
                              "Unexpected email processing error: EmailRequestId=[{}]",
                              emailRequestId,
                              error));
            },
            error -> {
              log.error("Failed to save email record: EmailRequestId=[{}]", emailRequestId, error);

              if (ctx.channel().isActive()) {
                ServerUtils.sendResponse(
                    ctx,
                    "Failed to process email request",
                    HttpResponseStatus.INTERNAL_SERVER_ERROR);
              }
            });
  }

  private void handleFindEmailRequest(
      final ChannelHandlerContext ctx, final FullHttpRequest fullHttpRequest) {

    final String emailRequestId =
        ServerUtils.getQueryParam(fullHttpRequest.uri(), Constants.MONGO_COLUMN_EMAIL_REQ_ID, "");

    if (CommonUtilities.isEmpty(emailRequestId)) {
      ServerUtils.sendResponse(
          ctx, "EmailRequestId not found or invalid...", HttpResponseStatus.BAD_REQUEST);
      return;
    }

    emailRepository
        .find(emailRequestId)
        .switchIfEmpty(
            Mono.error(
                new NoSuchElementException(
                    "Email Record Entity Not Found by EmailRequestId: " + emailRequestId)))
        .subscribe(
            emailRecord -> ServerUtils.sendResponse(ctx, emailRecord, HttpResponseStatus.OK, ""),
            error -> {
              if (error instanceof NoSuchElementException) {
                ServerUtils.sendResponse(
                    ctx,
                    "Email Record Entity Not Found by EmailRequestId",
                    HttpResponseStatus.NOT_FOUND);
              } else {
                log.error(
                    "Error finding email record by EmailRequestId: [{}]", emailRequestId, error);

                ServerUtils.sendResponse(
                    ctx, "Internal Server Error", HttpResponseStatus.INTERNAL_SERVER_ERROR);
              }
            });
  }

  private EmailRecord createEmailRecordEntity(final EmailRequest emailRequest) {
    final String emailRequestId = UUID.randomUUID().toString();
    final String emailFrom = CommonUtilities.getSystemEnvProperty(Constants.ENV_SMTP_EMAIL);
    final String emailTo = String.join(",", emailRequest.recipients().emailTo());
    final String emailCc =
        CommonUtilities.isEmpty(emailRequest.recipients().emailCc())
            ? ""
            : String.join(",", emailRequest.recipients().emailCc());
    final String emailBcc =
        CommonUtilities.isEmpty(emailRequest.recipients().emailBcc())
            ? ""
            : String.join(",", emailRequest.recipients().emailBcc());
    boolean hasHtmlBody = !CommonUtilities.isEmpty(emailRequest.htmlBody());
    boolean hasTextBody = !CommonUtilities.isEmpty(emailRequest.textBody());
    boolean hasAttachments = !CommonUtilities.isEmpty(emailRequest.attachments());

    return new EmailRecord(
        emailRequestId,
        emailRequest.subject(),
        hasHtmlBody,
        hasTextBody,
        hasAttachments,
        emailFrom,
        emailTo,
        emailCc,
        emailBcc,
        Instant.now(),
        null,
        null);
  }

  private boolean validateEmailRequest(final EmailRequest emailRequest) {
    if (emailRequest == null) {
      return false;
    }
    if (CommonUtilities.isEmpty(emailRequest.subject())
        || (CommonUtilities.isEmpty(emailRequest.textBody())
            && CommonUtilities.isEmpty(emailRequest.htmlBody()))) {
      return false;
    }
    return emailRequest.recipients() != null
        && !CommonUtilities.isEmpty(emailRequest.recipients().emailTo());
  }

  public Mono<Void> sendEmailAsync(EmailRequest emailRequest, String emailRequestId) {
    return Mono.fromRunnable(
            () -> {
              try {
                emailService.sendEmail(emailRequest);
              } catch (MessagingException e) {
                throw new RuntimeException(e);
              }
            })
        .subscribeOn(Schedulers.boundedElastic())
        .then(emailRepository.update(emailRequestId, Instant.now(), ""))
        .doOnSuccess(
            unused -> log.info("Email sent successfully: EmailRequestId=[{}]", emailRequestId))
        .onErrorResume(
            ex -> {
              log.error("Failed to send email: EmailRequestId=[{}]", emailRequestId, ex);
              return emailRepository
                  .update(
                      emailRequestId,
                      null,
                      ex.getMessage() != null ? ex.getMessage() : "Unknown error")
                  .onErrorResume(
                      updateError -> {
                        log.error(
                            "Failed to update email record after delivery failure: EmailRequestId=[{}]",
                            emailRequestId,
                            updateError);
                        return Mono.empty();
                      });
            });
  }
}

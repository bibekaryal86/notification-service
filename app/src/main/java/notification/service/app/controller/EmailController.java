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
      final HttpMethod httpMethod,
      String requestContext) {

    switch (requestUriLessParams) {
      case Constants.SEND_EMAIL -> {
        if (httpMethod.equals(HttpMethod.POST)) {
          handleSendEmailRequest(ctx, fullHttpRequest, requestContext);
        } else {
          ServerUtils.sendResponseMethodNotAllowed(ctx, requestContext);
        }
      }
      case Constants.FIND_EMAIL -> {
        if (httpMethod.equals(HttpMethod.GET)) {
          handleFindEmailRequest(ctx, fullHttpRequest, requestContext);
        } else {
          ServerUtils.sendResponseMethodNotAllowed(ctx, requestContext);
        }
      }
      case null, default ->
          ServerUtils.sendResponse(
              ctx,
              "EmailController Mapping Not Found...",
              HttpResponseStatus.NOT_FOUND,
              requestContext);
    }
  }

  private void handleSendEmailRequest(
      final ChannelHandlerContext ctx,
      final FullHttpRequest fullHttpRequest,
      final String requestContext) {

    final EmailRequest emailRequest;
    try {
      emailRequest = ServerUtils.getRequestBody(fullHttpRequest, EmailRequest.class);
    } catch (IllegalArgumentException ex) {
      log.error("[{}] Malformed EmailRequest body", requestContext, ex);

      ServerUtils.sendResponse(
          ctx, "Malformed Request Body...", HttpResponseStatus.BAD_REQUEST, requestContext);
      return;
    }

    if (!validateEmailRequest(emailRequest)) {
      log.error(
          "[{}] EmailRequest not found or invalid: EmailRequest=[{}]",
          requestContext,
          emailRequest);

      ServerUtils.sendResponse(
          ctx,
          "EmailRequest Not Found or Invalid...",
          HttpResponseStatus.BAD_REQUEST,
          requestContext);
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
                  String.format(
                      Constants.SIMPLE_JSON_RESPONSE,
                      Constants.MONGO_COLUMN_EMAIL_REQ_ID,
                      emailRequestId),
                  requestContext);

              sendEmailAsync(emailRequest, emailRequestId, requestContext)
                  .subscribe(
                      unused -> {},
                      error ->
                          log.error(
                              "[{}] Unexpected email processing error: EmailRequestId=[{}]",
                              requestContext,
                              emailRequestId,
                              error));
            },
            error -> {
              log.error(
                  "[{}] Failed to save email record: EmailRequestId=[{}]",
                  requestContext,
                  emailRequestId,
                  error);

              if (ctx.channel().isActive()) {
                ServerUtils.sendResponse(
                    ctx,
                    "Failed to Process Email Request...",
                    HttpResponseStatus.INTERNAL_SERVER_ERROR,
                    requestContext);
              }
            });
  }

  private void handleFindEmailRequest(
      final ChannelHandlerContext ctx,
      final FullHttpRequest fullHttpRequest,
      final String requestContext) {
    final String emailRequestId =
        ServerUtils.getQueryParam(fullHttpRequest.uri(), Constants.MONGO_COLUMN_EMAIL_REQ_ID, "");

    if (CommonUtilities.isEmpty(emailRequestId)) {
      ServerUtils.sendResponse(
          ctx,
          "EmailRequestId Not Found or Invalid...",
          HttpResponseStatus.BAD_REQUEST,
          requestContext);
      return;
    }

    emailRepository
        .find(emailRequestId)
        .switchIfEmpty(
            Mono.error(
                new NoSuchElementException(
                    String.format(
                        "[%s] Email Record Entity Not Found by EmailRequestId: %s",
                        requestContext, emailRequestId))))
        .subscribe(
            emailRecord ->
                ServerUtils.sendResponse(
                    ctx, emailRecord, HttpResponseStatus.OK, "", requestContext),
            error -> {
              if (error instanceof NoSuchElementException) {
                ServerUtils.sendResponse(
                    ctx,
                    "Email Record Entity Not Found by EmailRequestId...",
                    HttpResponseStatus.NOT_FOUND,
                    requestContext);
              } else {
                log.error(
                    "[{}] Error finding email record by EmailRequestId: [{}]",
                    requestContext,
                    emailRequestId,
                    error);

                ServerUtils.sendResponse(
                    ctx,
                    "Internal Server Error...",
                    HttpResponseStatus.INTERNAL_SERVER_ERROR,
                    requestContext);
              }
            });
  }

  private EmailRecord createEmailRecordEntity(final EmailRequest emailRequest) {
    final String emailRequestId = UUID.randomUUID().toString();
    final String emailFrom = CommonUtilities.getSystemEnvProperty(Constants.ENV_SMTP_EMAIL);
    final String emailTo = String.join(",", emailRequest.recipients().to());
    final String emailCc =
        CommonUtilities.isEmpty(emailRequest.recipients().cc())
            ? ""
            : String.join(",", emailRequest.recipients().cc());
    final String emailBcc =
        CommonUtilities.isEmpty(emailRequest.recipients().bcc())
            ? ""
            : String.join(",", emailRequest.recipients().bcc());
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
        && !CommonUtilities.isEmpty(emailRequest.recipients().to());
  }

  public Mono<Void> sendEmailAsync(
      EmailRequest emailRequest, String emailRequestId, String requestContext) {
    return Mono.fromRunnable(
            () -> {
              try {
                emailService.sendEmail(emailRequest);
              } catch (MessagingException e) {
                throw new RuntimeException(e);
              }
            })
        .subscribeOn(Schedulers.boundedElastic())
        .doOnSuccess(unused ->
            log.info(
                "[{}] Email sent successfully: EmailRequestId=[{}]",
                requestContext,
                emailRequestId))
        .then(markEmailSent(emailRequestId, requestContext))
        .onErrorResume(ex -> {
          log.error(
              "[{}] Failed to send email: EmailRequestId=[{}]", requestContext, emailRequestId, ex);
          return emailRepository
              .update(
                  emailRequestId, null, ex.getMessage() != null ? ex.getMessage() : "Unknown error")
              .onErrorResume(updateError -> {
                log.error(
                    "[{}] Failed to update email record after delivery failure: EmailRequestId=[{}]",
                    requestContext,
                    emailRequestId,
                    updateError);
                return Mono.empty();
              });
        });
  }

  private Mono<Void> markEmailSent(final String emailRequestId, final String requestContext) {
    return Mono.defer(() -> emailRepository.update(emailRequestId, Instant.now(), ""))
        .onErrorResume(updateError -> {
          log.error(
              "[{}] Email was sent, but failed to update email record: EmailRequestId=[{}]",
              requestContext,
              emailRequestId,
              updateError);
          return Mono.empty();
        });
  }
}

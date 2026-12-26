package notification.service.app.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.bibekaryal86.shdsvc.helpers.CommonUtilities;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpMethod;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import notification.service.app.TestFixtures;
import notification.service.app.model.EmailRecord;
import notification.service.app.model.EmailRequest;
import notification.service.app.repository.EmailRepository;
import notification.service.app.service.EmailService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;

/** Runs requests through the logging, security and routing handlers without opening a socket. */
class NettyPipelineTest {
  private static final String AUTH = CommonUtilities.getBasicAuth("test-user", "test-password");
  private static final String SEND = "/api/v1/email/send";
  private static final String FIND = "/api/v1/email/find";

  private final EmailService emailService = mock(EmailService.class);
  private final EmailRepository emailRepository = mock(EmailRepository.class);

  private record Result(int status, String body, boolean channelOpen) {}

  private Result call(String method, String uri, String body, String auth) {
    EmbeddedChannel channel =
        new EmbeddedChannel(
            new NettyServerLogging(),
            new NettyServerSecurity(),
            new NettyServerHandler(emailService, emailRepository));
    FullHttpRequest request = TestFixtures.request(HttpMethod.valueOf(method), uri, body);
    if (auth != null) {
      request.headers().set(HttpHeaderNames.AUTHORIZATION, auth);
    }

    channel.writeInbound(request);
    assertEquals(0, request.refCnt(), "request buffer not released exactly once");

    FullHttpResponse response = channel.readOutbound();
    assertNotNull(response, "no response written");
    assertEquals("application/json", response.headers().get(HttpHeaderNames.CONTENT_TYPE));
    assertEquals(
        response.content().readableBytes(),
        response.headers().getInt(HttpHeaderNames.CONTENT_LENGTH));
    String responseBody = response.content().toString(StandardCharsets.UTF_8);
    response.release();
    assertNull(channel.readOutbound(), "more than one response written");
    return new Result(response.status().code(), responseBody, channel.isOpen());
  }

  @Test
  void pingNeedsNoAuthAndClosesConnection() {
    Result result = call("GET", "/api/v1/tests/ping", null, null);

    assertEquals(200, result.status());
    assertEquals("{\"ping\": \"successful\"}", result.body());
    assertFalse(result.channelOpen());
  }

  @ParameterizedTest
  @ValueSource(strings = {"Basic d3Jvbmc6d3Jvbmc=", "Bearer token"})
  void rejectsWrongCredentials(String auth) {
    Result result = call("POST", SEND, TestFixtures.VALID_EMAIL_JSON, auth);

    assertEquals(401, result.status());
    assertTrue(result.body().contains("Not Authenticated"));
    verifyNoInteractions(emailService, emailRepository);
  }

  @Test
  void rejectsMissingCredentials() {
    Result result = call("POST", SEND, TestFixtures.VALID_EMAIL_JSON, null);

    assertEquals(401, result.status());
    assertTrue(result.body().contains("Not Authorized"));
    verifyNoInteractions(emailService, emailRepository);
  }

  @ParameterizedTest
  @CsvSource({
    "POST, /api/v1/tests/ping, 405",
    "GET, /api/v1/email/send, 405",
    "POST, /api/v1/email/find, 405",
    "GET, /api/v1/tests/unknown, 404",
    "GET, /api/v1/email/unknown, 404",
    "GET, /unknown, 404"
  })
  void rejectsUnknownRoutesAndMethods(String method, String uri, int status) {
    assertEquals(status, call(method, uri, null, AUTH).status());
    verifyNoInteractions(emailService, emailRepository);
  }

  @Test
  void acceptsValidEmailThenSavesAndSendsIt() throws Exception {
    when(emailRepository.save(any())).thenAnswer(i -> Mono.just(i.getArgument(0)));
    when(emailRepository.update(any(), any(), any())).thenReturn(Mono.empty());

    Result result = call("POST", SEND, TestFixtures.VALID_EMAIL_JSON, AUTH);

    ArgumentCaptor<EmailRecord> captor = ArgumentCaptor.forClass(EmailRecord.class);
    verify(emailRepository).save(captor.capture());
    EmailRecord saved = captor.getValue();
    assertEquals(202, result.status());
    assertEquals(
        saved.emailRequestId(),
        CommonUtilities.objectMapperProvider()
            .readTree(result.body())
            .get("emailRequestId")
            .asText());
    assertEquals("Subject", saved.subject());
    assertEquals("sender@example.com", saved.emailFrom());
    assertEquals("to1@example.com,to2@example.com", saved.emailTo());
    assertEquals("cc@example.com", saved.emailCc());
    assertEquals("", saved.emailBcc());
    assertTrue(saved.hasHtmlBody());
    assertFalse(saved.hasTextBody());
    assertFalse(saved.hasAttachments());
    assertNotNull(saved.receivedAt());
    assertNull(saved.sentAt());
    verify(emailService, timeout(5000)).sendEmail(any(EmailRequest.class));
    verify(emailRepository, timeout(5000))
        .update(eq(saved.emailRequestId()), any(Instant.class), eq(""));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "{}",
        "{\"textBody\":\"t\",\"recipients\":{\"to\":[\"a@example.com\"]}}",
        "{\"subject\":\"s\",\"recipients\":{\"to\":[\"a@example.com\"]}}",
        "{\"subject\":\"s\",\"textBody\":\"t\"}",
        "{\"subject\":\"s\",\"textBody\":\"t\",\"recipients\":{\"to\":[]}}"
      })
  void rejectsIncompleteEmail(String body) {
    assertEquals(400, call("POST", SEND, body, AUTH).status());
    verifyNoInteractions(emailService, emailRepository);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{not json", "[]", "{\"recipients\":\"a@example.com\"}"})
  void rejectsMalformedBody(String body) {
    Result result = call("POST", SEND, body, AUTH);

    assertEquals(400, result.status());
    assertTrue(result.body().contains("Malformed Request Body"));
    verifyNoInteractions(emailService, emailRepository);
  }

  @Test
  void doesNotSendWhenSaveFails() throws Exception {
    when(emailRepository.save(any())).thenReturn(Mono.error(new IllegalStateException("db down")));

    Result result = call("POST", SEND, TestFixtures.VALID_EMAIL_JSON, AUTH);

    assertEquals(500, result.status());
    assertFalse(result.body().contains("db down"), "internal error leaked to client");
    verify(emailService, never()).sendEmail(any());
  }

  @Test
  void returnsServerErrorWhenHandlerThrows() {
    when(emailRepository.find("id-1")).thenThrow(new IllegalStateException("unexpected"));

    assertEquals(500, call("GET", FIND + "?emailRequestId=id-1", null, AUTH).status());
  }

  @Test
  void findsEmail() throws Exception {
    when(emailRepository.find("id-1"))
        .thenReturn(
            Mono.just(
                new EmailRecord(
                    "id-1",
                    "Subject",
                    true,
                    false,
                    false,
                    "f",
                    "t",
                    "",
                    "",
                    Instant.EPOCH,
                    null,
                    null)));

    Result result = call("GET", FIND + "?emailRequestId=id-1", null, AUTH);

    assertEquals(200, result.status());
    JsonNode json = CommonUtilities.objectMapperProvider().readTree(result.body());
    assertEquals("id-1", json.get("emailRequestId").asText());
    assertEquals("Subject", json.get("subject").asText());
    assertTrue(json.get("hasHtmlBody").asBoolean());
  }

  @Test
  void findReportsClientAndServerErrors() {
    when(emailRepository.find("missing")).thenReturn(Mono.empty());
    when(emailRepository.find("broken"))
        .thenReturn(Mono.error(new IllegalStateException("db down")));

    assertEquals(400, call("GET", FIND, null, AUTH).status());
    assertEquals(404, call("GET", FIND + "?emailRequestId=missing", null, AUTH).status());
    Result broken = call("GET", FIND + "?emailRequestId=broken", null, AUTH);
    assertEquals(500, broken.status());
    assertFalse(broken.body().contains("db down"), "internal error leaked to client");
  }
}

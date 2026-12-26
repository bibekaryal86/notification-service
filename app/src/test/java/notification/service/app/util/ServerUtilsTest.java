package notification.service.app.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.handler.codec.http.HttpMethod;
import java.util.List;
import notification.service.app.TestFixtures;
import notification.service.app.model.EmailRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ServerUtilsTest {

  @ParameterizedTest
  @CsvSource({
    "/api/v1/email/find, /api/v1/email/find",
    "/api/v1/email/find/, /api/v1/email/find",
    "/api/v1/email/find?a=1, /api/v1/email/find",
    "/api/v1/email/find/?a=1&b=2, /api/v1/email/find"
  })
  void stripsQueryStringAndTrailingSlash(String uri, String expected) {
    assertEquals(expected, ServerUtils.getRequestUriLessParams(uri));
  }

  @Test
  void readsQueryParams() {
    assertEquals("1", ServerUtils.getQueryParam("/x?a=1&a=2", "a", "default"));
    assertEquals("b c", ServerUtils.getQueryParam("/x?a=b%20c", "a", "default"));
    assertEquals("default", ServerUtils.getQueryParam("/x?b=1", "a", "default"));
    assertEquals("default", ServerUtils.getQueryParam("/x", "a", "default"));
    assertEquals(List.of("1", "2"), ServerUtils.getQueryParams("/x?a=1&a=2").get("a"));
  }

  @Test
  void deserializesRequestBody() {
    EmailRequest result =
        ServerUtils.getRequestBody(
            TestFixtures.request(HttpMethod.POST, "/", TestFixtures.VALID_EMAIL_JSON),
            EmailRequest.class);

    assertEquals("Subject", result.subject());
    assertEquals(List.of("to1@example.com", "to2@example.com"), result.recipients().to());
    assertNull(result.textBody());
  }

  @Test
  void returnsNullForEmptyBody() {
    assertNull(
        ServerUtils.getRequestBody(
            TestFixtures.request(HttpMethod.POST, "/", ""), EmailRequest.class));
  }

  @Test
  void throwsForMalformedBody() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            ServerUtils.getRequestBody(
                TestFixtures.request(HttpMethod.POST, "/", "{not json"), EmailRequest.class));
  }
}

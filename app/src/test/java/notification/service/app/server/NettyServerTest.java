package notification.service.app.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import notification.service.app.model.ServerConfig;
import notification.service.app.repository.EmailRepository;
import notification.service.app.service.EmailService;
import org.junit.jupiter.api.Test;

class NettyServerTest {

  private static NettyServer server(int port) {
    return new NettyServer(
        new ServerConfig(port, 1, 1, 1024, 1000, 16),
        mock(EmailService.class),
        mock(EmailRepository.class));
  }

  private static int freePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    }
  }

  @Test
  void servesHttpWithCorsAndContentLimit() throws Exception {
    int port = freePort();
    try (NettyServer server = server(port);
        HttpClient client = HttpClient.newHttpClient()) {
      server.start();
      URI uri = URI.create("http://localhost:" + port + "/api/v1/tests/ping");

      HttpResponse<String> ping =
          client.send(
              HttpRequest.newBuilder(uri)
                  .version(HttpClient.Version.HTTP_1_1)
                  .timeout(Duration.ofSeconds(10))
                  .header("Origin", "http://example.com")
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertEquals(200, ping.statusCode());
      assertEquals("*", ping.headers().firstValue("access-control-allow-origin").orElse(null));

      HttpResponse<String> tooLarge =
          client.send(
              HttpRequest.newBuilder(uri)
                  .version(HttpClient.Version.HTTP_1_1)
                  .timeout(Duration.ofSeconds(10))
                  .POST(HttpRequest.BodyPublishers.ofString("x".repeat(2048)))
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertEquals(413, tooLarge.statusCode());

      assertThrows(IllegalStateException.class, server::start);
    }
  }

  @Test
  void enforcesLifecycle() {
    NettyServer server = server(0);
    assertThrows(IllegalStateException.class, server::awaitTermination);

    server.close();
    server.close();

    assertThrows(IllegalStateException.class, server::start);
  }

  @Test
  void failsToStartWhenPortIsTaken() throws Exception {
    try (ServerSocket taken = new ServerSocket(0);
        NettyServer server = server(taken.getLocalPort())) {
      assertThrows(RuntimeException.class, server::start);
    }
  }
}

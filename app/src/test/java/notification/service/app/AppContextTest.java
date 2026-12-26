package notification.service.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.mongodb.reactivestreams.client.MongoDatabase;
import notification.service.app.model.EmailRecord;
import notification.service.app.service.EmailService;
import notification.service.app.util.Constants;
import org.junit.jupiter.api.Test;

class AppContextTest {

  @Test
  @SuppressWarnings("unchecked")
  void wiresDependenciesAndClosesMongoClient() {
    MongoClient mongoClient = mock(MongoClient.class);
    MongoDatabase database = mock(MongoDatabase.class);
    EmailService emailService = mock(EmailService.class);
    when(mongoClient.getDatabase("test-db")).thenReturn(database);
    when(database.getCollection(anyString(), any(Class.class)))
        .thenReturn((MongoCollection<EmailRecord>) mock(MongoCollection.class));

    try (AppContext appContext = new AppContext(mongoClient, emailService)) {
      assertSame(emailService, appContext.getEmailService());
      assertNotNull(appContext.getEmailRepository());
      assertEquals(9999, appContext.getServerConfig().port());
      assertEquals(Constants.MAX_CONTENT_LENGTH, appContext.getServerConfig().maxContentLength());
    }

    verify(mongoClient).close();
  }

  @Test
  void rejectsNullMongoClient() {
    assertThrows(NullPointerException.class, () -> new AppContext(null, mock(EmailService.class)));
  }
}

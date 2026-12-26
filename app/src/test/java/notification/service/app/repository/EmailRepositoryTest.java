package notification.service.app.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.MongoClientSettings;
import com.mongodb.client.result.InsertOneResult;
import com.mongodb.client.result.UpdateResult;
import com.mongodb.reactivestreams.client.FindPublisher;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.mongodb.reactivestreams.client.MongoDatabase;
import java.time.Instant;
import notification.service.app.model.EmailRecord;
import notification.service.app.util.Constants;
import org.bson.BsonDocument;
import org.bson.BsonString;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;

@SuppressWarnings("unchecked")
class EmailRepositoryTest {
  private static final EmailRecord RECORD =
      new EmailRecord(
          "id-1", "Subject", true, false, false, "f", "t", "", "", Instant.EPOCH, null, null);

  private MongoCollection<EmailRecord> collection;
  private EmailRepository repository;

  @BeforeEach
  void setUp() {
    MongoClient client = mock(MongoClient.class);
    MongoDatabase database = mock(MongoDatabase.class);
    collection = mock(MongoCollection.class);
    when(client.getDatabase("db")).thenReturn(database);
    when(database.getCollection(Constants.MONGO_COLLECTION_EMAIL, EmailRecord.class))
        .thenReturn(collection);
    repository = new EmailRepository(client, "db");
  }

  private static BsonDocument render(Bson bson) {
    return bson.toBsonDocument(BsonDocument.class, MongoClientSettings.getDefaultCodecRegistry());
  }

  @Test
  void saveInsertsAndReturnsRecord() {
    when(collection.insertOne(RECORD))
        .thenReturn(Mono.just(InsertOneResult.acknowledged(new BsonString("id-1"))));

    assertSame(RECORD, repository.save(RECORD).block());
  }

  @Test
  void savePropagatesError() {
    when(collection.insertOne(RECORD)).thenReturn(Mono.error(new IllegalStateException("down")));

    Mono<EmailRecord> result = repository.save(RECORD);

    assertThrows(IllegalStateException.class, result::block);
  }

  @Test
  void updateSetsSentAtAndErrorMessageById() {
    when(collection.updateOne(any(Bson.class), any(Bson.class)))
        .thenReturn(Mono.just(UpdateResult.acknowledged(1, 1L, null)));
    Instant sentAt = Instant.parse("2026-01-02T03:04:05Z");

    repository.update("id-1", sentAt, "oops").block();

    ArgumentCaptor<Bson> filter = ArgumentCaptor.forClass(Bson.class);
    ArgumentCaptor<Bson> update = ArgumentCaptor.forClass(Bson.class);
    verify(collection).updateOne(filter.capture(), update.capture());
    assertEquals(BsonDocument.parse("{_id: 'id-1'}"), render(filter.getValue()));
    BsonDocument set = render(update.getValue()).getDocument("$set");
    assertEquals(sentAt.toEpochMilli(), set.getDateTime("sentAt").getValue());
    assertEquals("oops", set.getString("errorMessage").getValue());
  }

  @Test
  void findQueriesById() {
    FindPublisher<EmailRecord> publisher = mock(FindPublisher.class);
    ArgumentCaptor<Bson> filter = ArgumentCaptor.forClass(Bson.class);
    when(collection.find(filter.capture())).thenReturn(publisher);
    when(publisher.first()).thenReturn(Mono.just(RECORD));

    assertSame(RECORD, repository.find("id-1").block());
    assertEquals(BsonDocument.parse("{_id: 'id-1'}"), render(filter.getValue()));
  }

  @Test
  void findIsEmptyWhenMissing() {
    FindPublisher<EmailRecord> publisher = mock(FindPublisher.class);
    when(collection.find(any(Bson.class))).thenReturn(publisher);
    when(publisher.first()).thenReturn(Mono.empty());

    assertNull(repository.find("missing").block());
  }
}

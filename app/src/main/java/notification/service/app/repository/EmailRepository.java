package notification.service.app.repository;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexModel;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Updates;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.mongodb.reactivestreams.client.MongoDatabase;
import java.time.Instant;
import java.util.List;
import notification.service.app.model.EmailRecord;
import notification.service.app.util.Constants;
import reactor.core.publisher.Mono;

public class EmailRepository {
  private final MongoCollection<EmailRecord> emailCollection;

  public EmailRepository(final MongoClient mongoClient, final String dbName) {
    MongoDatabase database = mongoClient.getDatabase(dbName);
    this.emailCollection =
        database.getCollection(Constants.MONGO_COLLECTION_EMAIL, EmailRecord.class);
    // createIndexes();
  }

  public Mono<EmailRecord> save(EmailRecord emailRecord) {
    return Mono.from(emailCollection.insertOne(emailRecord)).thenReturn(emailRecord);
  }

  public Mono<Void> update(String emailRequestId, Instant sentAt, String errorMessage) {

    return Mono.from(
            emailCollection.updateOne(
                Filters.eq("_id", emailRequestId),
                Updates.combine(
                    Updates.set("sentAt", sentAt), Updates.set("errorMessage", errorMessage))))
        .then();
  }

  public Mono<EmailRecord> find(final String emailRequestId) {
    return Mono.from(emailCollection.find(Filters.eq("_id", emailRequestId)).first());
  }

  // not needed because emailRequestId is saved as _id which is already indexed by default
  private void createIndexes() {
    emailCollection.createIndexes(
        List.of(
            new IndexModel(
                Filters.eq(Constants.MONGO_COLUMN_EMAIL_REQ_ID, 1),
                new IndexOptions().name(Constants.MONGO_INDEX_EMAIL_REQUEST_ID))));
  }
}

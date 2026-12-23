package notification.service.app;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoClients;
import io.github.bibekaryal86.shdsvc.helpers.CommonUtilities;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import java.util.Objects;
import java.util.Properties;
import notification.service.app.model.ServerConfig;
import notification.service.app.repository.EmailRepository;
import notification.service.app.service.EmailService;
import notification.service.app.util.Constants;
import org.bson.codecs.configuration.CodecRegistries;
import org.bson.codecs.configuration.CodecRegistry;
import org.bson.codecs.jsr310.Jsr310CodecProvider;
import org.bson.codecs.pojo.PojoCodecProvider;

public class AppContext implements AutoCloseable {
  private final MongoClient mongoClient;
  private final ServerConfig serverConfig;
  private final EmailRepository emailRepository;
  private final EmailService emailService;

  public AppContext() {
    this(createMongoClient(), createMailSession());
  }

  public AppContext(MongoClient mongoClient, Session mailSession) {
    this.serverConfig = createNettyServerConfig();
    this.mongoClient = Objects.requireNonNull(mongoClient);

    final String dbName = CommonUtilities.getSystemEnvProperty(Constants.ENV_DB_NAME);
    this.emailRepository = new EmailRepository(mongoClient, dbName);

    final String smtpEmail = CommonUtilities.getSystemEnvProperty(Constants.ENV_SMTP_EMAIL);
    this.emailService = new EmailService(smtpEmail, mailSession);
  }

  private static MongoClient createMongoClient() {
    final String dbUsername = CommonUtilities.getSystemEnvProperty(Constants.ENV_DB_USER);
    final String dbPassword = CommonUtilities.getSystemEnvProperty(Constants.ENV_DB_PWD);

    final String connectionString =
        String.format("mongodb+srv://%s:%s@cluster0.lzn71yk.mongodb.net/", dbUsername, dbPassword);

    CodecRegistry codecRegistry =
        CodecRegistries.fromRegistries(
            MongoClientSettings.getDefaultCodecRegistry(),
            CodecRegistries.fromProviders(
                new Jsr310CodecProvider(), PojoCodecProvider.builder().automatic(true).build()));

    MongoClientSettings settings =
        MongoClientSettings.builder()
            .applyConnectionString(new ConnectionString(connectionString))
            .codecRegistry(codecRegistry)
            .build();

    return MongoClients.create(settings);
  }

  private static Session createMailSession() {
    final String smtpHost = CommonUtilities.getSystemEnvProperty(Constants.ENV_SMTP_HOST);
    final int smtpPort =
        Integer.parseInt(CommonUtilities.getSystemEnvProperty(Constants.ENV_SMTP_PORT));
    final String smtpEmail = CommonUtilities.getSystemEnvProperty(Constants.ENV_SMTP_EMAIL);
    final String smtpPassword = CommonUtilities.getSystemEnvProperty(Constants.ENV_SMTP_PWD);

    Properties properties = new Properties();
    properties.put("mail.smtp.host", smtpHost);
    properties.put("mail.smtp.port", smtpPort);
    properties.put("mail.smtp.auth", "true");
    properties.put("mail.smtp.starttls.enable", "true");

    return Session.getInstance(
        properties,
        new jakarta.mail.Authenticator() {
          protected PasswordAuthentication getPasswordAuthentication() {
            return new PasswordAuthentication(smtpEmail, smtpPassword);
          }
        });
  }

  private static ServerConfig createNettyServerConfig() {
    int serverPort =
        Integer.parseInt(
            CommonUtilities.getSystemEnvProperty(
                Constants.ENV_SERVER_PORT, Constants.ENV_PORT_DEFAULT));

    return new ServerConfig(
        serverPort,
        Constants.BOSS_GROUP_THREADS,
        Constants.WORKER_GROUP_THREADS,
        Constants.MAX_CONTENT_LENGTH,
        Constants.CONNECT_TIMEOUT_MILLIS,
        Constants.SSO_BACKLOG);
  }

  @Override
  public void close() {
    mongoClient.close();
  }

  public EmailRepository getEmailRepository() {
    return emailRepository;
  }

  public EmailService getEmailService() {
    return emailService;
  }

  public ServerConfig getServerConfig() {
    return serverConfig;
  }
}

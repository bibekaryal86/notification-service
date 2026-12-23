package notification.service.app.server;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.cors.CorsConfigBuilder;
import io.netty.handler.codec.http.cors.CorsHandler;
import java.util.Objects;
import notification.service.app.model.ServerConfig;
import notification.service.app.repository.EmailRepository;
import notification.service.app.service.EmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class NettyServer implements AutoCloseable {

  private static final Logger log = LoggerFactory.getLogger(NettyServer.class);

  private final ServerConfig config;
  private final EmailService emailService;
  private final EmailRepository emailRepository;

  private EventLoopGroup bossGroup;
  private EventLoopGroup workerGroup;
  private ChannelFuture serverChannelFuture;

  private boolean started;
  private boolean closed;

  public NettyServer(
      final ServerConfig config,
      final EmailService emailService,
      final EmailRepository emailRepository) {
    this.config = Objects.requireNonNull(config, "config cannot be null");
    this.emailService = Objects.requireNonNull(emailService, "emailService cannot be null");
    this.emailRepository =
        Objects.requireNonNull(emailRepository, "emailRepository cannot be null");
  }

  public synchronized void start() {
    if (closed) {
      throw new IllegalStateException("Netty server has already been closed");
    }

    if (started) {
      throw new IllegalStateException("Netty server has already been started");
    }

    try {
      bossGroup = new MultiThreadIoEventLoopGroup(config.bossThreads(), NioIoHandler.newFactory());

      workerGroup =
          new MultiThreadIoEventLoopGroup(config.workerThreads(), NioIoHandler.newFactory());

      ServerBootstrap serverBootstrap = new ServerBootstrap();

      serverBootstrap
          .group(bossGroup, workerGroup)
          .channel(NioServerSocketChannel.class)
          .option(ChannelOption.SO_BACKLOG, config.soBacklog())
          .childOption(ChannelOption.SO_KEEPALIVE, true)
          .childOption(ChannelOption.TCP_NODELAY, true)
          .childOption(ChannelOption.CONNECT_TIMEOUT_MILLIS, config.connectTimeoutMillis())
          .childHandler(createChannelInitializer());

      serverChannelFuture = serverBootstrap.bind(config.port()).sync();

      started = true;
      log.info("Server started on port [{}]", config.port());
    } catch (Exception ex) {
      close();
      throw new RuntimeException("Failed to start Netty server", ex);
    }
  }

  private ChannelInitializer<SocketChannel> createChannelInitializer() {
    return new ChannelInitializer<>() {
      @Override
      protected void initChannel(SocketChannel ch) {
        ch.pipeline()
            .addLast(new HttpServerCodec())
            .addLast(new HttpObjectAggregator(config.maxContentLength()))
            .addLast(newCorsHandler())
            .addLast(new NettyServerLogging())
            .addLast(new NettyServerSecurity())
            .addLast(new NettyServerHandler(emailService, emailRepository));
      }
    };
  }

  public void awaitTermination() throws InterruptedException {
    if (serverChannelFuture == null) {
      throw new IllegalStateException("Netty server has not been started");
    }

    serverChannelFuture.channel().closeFuture().sync();
  }

  @Override
  public synchronized void close() {
    if (closed) {
      return;
    }

    closed = true;
    log.info("Shutting down Netty server...");

    try {
      if (serverChannelFuture != null) {
        serverChannelFuture.channel().close().syncUninterruptibly();
      }
    } finally {
      try {
        if (workerGroup != null) {
          workerGroup.shutdownGracefully().syncUninterruptibly();
        }
      } finally {
        if (bossGroup != null) {
          bossGroup.shutdownGracefully().syncUninterruptibly();
        }
      }
    }

    log.info("Netty server stopped");
  }

  public CorsHandler newCorsHandler() {
    return new CorsHandler(
        CorsConfigBuilder.forAnyOrigin()
            .allowedRequestMethods(HttpMethod.GET, HttpMethod.POST)
            .allowedRequestHeaders(
                HttpHeaderNames.AUTHORIZATION,
                HttpHeaderNames.CONTENT_TYPE,
                HttpHeaderNames.CONTENT_LENGTH)
            .build());
  }
}

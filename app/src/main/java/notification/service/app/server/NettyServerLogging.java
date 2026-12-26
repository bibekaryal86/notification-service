package notification.service.app.server;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpResponseStatus;
import java.util.UUID;
import notification.service.app.model.HttpRequestWithContext;
import notification.service.app.model.HttpResponseWithContext;
import notification.service.app.util.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class NettyServerLogging extends ChannelDuplexHandler {
  private static final Logger log = LoggerFactory.getLogger(NettyServerLogging.class);

  private String getMemoryUsage() {
    final Runtime runtime = Runtime.getRuntime();

    final long totalMemory = runtime.totalMemory();
    final long freeMemory = runtime.freeMemory();
    final long usedMemory = totalMemory - freeMemory;
    final long maxMemory = runtime.maxMemory();

    return String.format(
        "HeapUsed=[%d MB], HeapTotal=[%d MB], HeapMax=[%d MB]",
        usedMemory / (1024 * 1024), totalMemory / (1024 * 1024), maxMemory / (1024 * 1024));
  }

  @Override
  public void channelRead(final ChannelHandlerContext channelHandlerContext, final Object object)
      throws Exception {
    if (object instanceof FullHttpRequest fullHttpRequest) {
      final String requestContext = UUID.randomUUID().toString();

      final String requestContentLength =
          fullHttpRequest
              .headers()
              .get(HttpHeaderNames.CONTENT_LENGTH, Constants.CONTENT_LENGTH_DEFAULT);
      log.info(
          "[{}] Request IN: [{}], [{}], [{}], [{}}",
          requestContext,
          fullHttpRequest.method(),
          fullHttpRequest.uri(),
          requestContentLength,
          getMemoryUsage());

      try {
        channelHandlerContext.fireChannelRead(
            new HttpRequestWithContext(fullHttpRequest, requestContext));
      } finally {
        fullHttpRequest.release();
      }
      return;
    }
    super.channelRead(channelHandlerContext, object);
  }

  @Override
  public void write(
      final ChannelHandlerContext channelHandlerContext,
      final Object object,
      final ChannelPromise channelPromise)
      throws Exception {
    if (object
        instanceof HttpResponseWithContext(FullHttpResponse fullHttpResponse, String context)) {
      final String responseContentLength =
          fullHttpResponse
              .headers()
              .get(HttpHeaderNames.CONTENT_LENGTH, Constants.CONTENT_LENGTH_DEFAULT);
      final HttpResponseStatus responseStatus = fullHttpResponse.status();

      log.info(
          "[{}] Response OUT: [{}], [{}], [{}]",
          context,
          responseStatus,
          responseContentLength,
          getMemoryUsage());

      channelHandlerContext.write(fullHttpResponse, channelPromise);
      return;
    }

    super.write(channelHandlerContext, object, channelPromise);
  }
}

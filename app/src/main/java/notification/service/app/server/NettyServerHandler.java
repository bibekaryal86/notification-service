package notification.service.app.server;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import notification.service.app.controller.AppTestController;
import notification.service.app.controller.EmailController;
import notification.service.app.repository.EmailRepository;
import notification.service.app.service.EmailService;
import notification.service.app.util.Constants;
import notification.service.app.util.ServerUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class NettyServerHandler extends ChannelInboundHandlerAdapter {
  private static final Logger log = LoggerFactory.getLogger(NettyServerHandler.class);

  private final AppTestController appTestController;
  private final EmailController emailController;

  public NettyServerHandler(
      final EmailService emailService, final EmailRepository emailRepository) {
    this.appTestController = new AppTestController();
    this.emailController = new EmailController(emailService, emailRepository);
  }

  @Override
  public void channelRead(final ChannelHandlerContext ctx, final Object msg) throws Exception {
    if (msg instanceof FullHttpRequest fullHttpRequest) {
      final HttpMethod httpMethod = fullHttpRequest.method();
      final String requestUriLessParams =
          ServerUtils.getRequestUriLessParams(fullHttpRequest.uri());

      if (requestUriLessParams.startsWith(Constants.APP_TESTS_CONTROLLER)) {
        log.info("Routing to AppTestController...");
        appTestController.handleRequest(ctx, requestUriLessParams, httpMethod);
      } else if (requestUriLessParams.startsWith(Constants.EMAIL_API_CONTROLLER)) {
        log.info("Routing to EmailController...");
        emailController.handleRequest(ctx, fullHttpRequest, requestUriLessParams, httpMethod);
      } else {
        ServerUtils.sendResponse(ctx, "Servlet Mapping Not Found...", HttpResponseStatus.NOT_FOUND);
      }
    } else {
      super.channelRead(ctx, msg);
    }
  }

  @Override
  public void exceptionCaught(
      final ChannelHandlerContext channelHandlerContext, final Throwable throwable) {
    log.error("Servlet Handler Exception Caught...", throwable);

    ServerUtils.sendResponse(
        channelHandlerContext,
        "Servlet Handler Exception Caught: " + throwable.getMessage(),
        HttpResponseStatus.INTERNAL_SERVER_ERROR);
  }
}

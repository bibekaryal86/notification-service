package notification.service.app.util;

import io.github.bibekaryal86.shdsvc.dtos.ResponseMetadata;
import io.github.bibekaryal86.shdsvc.dtos.ResponseWithMetadata;
import io.github.bibekaryal86.shdsvc.helpers.CommonUtilities;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufInputStream;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.codec.http.QueryStringDecoder;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import notification.service.app.model.HttpResponseWithContext;

public class ServerUtils {

  public static void sendResponseMethodNotAllowed(
      final ChannelHandlerContext ctx, String requestContext) {
    final ResponseWithMetadata responseWithMetadata =
        new ResponseWithMetadata(
            new ResponseMetadata(
                new ResponseMetadata.ResponseStatusInfo(
                    String.format("[%s] Http Method Not Allowed...", requestContext)),
                ResponseMetadata.emptyResponseCrudInfo(),
                ResponseMetadata.emptyResponsePageInfo()));
    sendResponse(
        ctx, responseWithMetadata, HttpResponseStatus.METHOD_NOT_ALLOWED, null, requestContext);
  }

  public static void sendResponse(
      final ChannelHandlerContext ctx,
      final String errMsg,
      final HttpResponseStatus status,
      final String requestContext) {
    final ResponseWithMetadata responseWithMetadata =
        new ResponseWithMetadata(
            new ResponseMetadata(
                new ResponseMetadata.ResponseStatusInfo(
                    String.format("[%s] %s", requestContext, errMsg)),
                ResponseMetadata.emptyResponseCrudInfo(),
                ResponseMetadata.emptyResponsePageInfo()));
    sendResponse(ctx, responseWithMetadata, status, null, requestContext);
  }

  public static void sendResponse(
      final ChannelHandlerContext ctx,
      final Object object,
      final HttpResponseStatus status,
      final String jsonString,
      final String requestContext) {
    final byte[] jsonResponse =
        CommonUtilities.isEmpty(jsonString)
            ? CommonUtilities.writeValueAsBytesNoEx(object)
            : jsonString.getBytes();
    final FullHttpResponse fullHttpResponse =
        new DefaultFullHttpResponse(
            HttpVersion.HTTP_1_1, status, Unpooled.wrappedBuffer(jsonResponse));
    fullHttpResponse.headers().set(HttpHeaderNames.CONTENT_LENGTH, jsonResponse.length);
    fullHttpResponse.headers().set(HttpHeaderNames.CONTENT_TYPE, HttpHeaderValues.APPLICATION_JSON);
    ctx.writeAndFlush(new HttpResponseWithContext(fullHttpResponse, requestContext))
        .addListener(ChannelFutureListener.CLOSE);
  }

  public static <T> T getRequestBody(final FullHttpRequest fullHttpRequest, final Class<T> tClass) {
    T requestBody = null;
    try {
      ByteBuf byteBuf = fullHttpRequest.content();
      if (byteBuf != null && byteBuf.readableBytes() > 0) {
        requestBody =
            CommonUtilities.objectMapperProvider()
                .readValue((InputStream) new ByteBufInputStream(byteBuf), tClass);
      }
    } catch (Exception ex) {
      throw new IllegalArgumentException("Error Deserializing Request Body...", ex);
    }

    return requestBody;
  }

  public static String getRequestUriLessParams(final String requestUri) {
    final String[] parts = requestUri.split("\\?");
    if (parts[0].endsWith("/")) {
      return parts[0].substring(0, parts[0].length() - 1);
    }
    return parts[0];
  }

  public static Map<String, List<String>> getQueryParams(final String requestUri) {
    QueryStringDecoder decoder = new QueryStringDecoder(requestUri);
    return decoder.parameters();
  }

  public static String getQueryParam(
      final String requestUri, final String paramName, final String defaultValue) {
    Map<String, List<String>> parameters = getQueryParams(requestUri);

    if (CommonUtilities.isEmpty(parameters)) {
      return defaultValue;
    }

    return parameters.getOrDefault(paramName, List.of(defaultValue)).getFirst();
  }
}

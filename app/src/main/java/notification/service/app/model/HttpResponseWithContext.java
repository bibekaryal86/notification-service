package notification.service.app.model;

import io.netty.handler.codec.http.FullHttpResponse;

public record HttpResponseWithContext(FullHttpResponse response, String context) {}

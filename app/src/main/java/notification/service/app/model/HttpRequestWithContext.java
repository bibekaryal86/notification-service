package notification.service.app.model;

import io.netty.handler.codec.http.FullHttpRequest;

public record HttpRequestWithContext(FullHttpRequest request, String context) {}

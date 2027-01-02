package com.budget.buddy.api.base;

import static org.assertj.core.api.Assertions.assertThat;

import com.budget.buddy.api.BaseIntegrationTest;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.tracing.Tracer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.context.request.ServletWebRequest;

@DirtiesContext
class OtlpLoggingIntegrationTest extends BaseIntegrationTest {
  private static final LinkedBlockingQueue<byte[]> batches = new LinkedBlockingQueue<>();
  private static HttpServer receiver;

  @DynamicPropertySource
  static void configure(DynamicPropertyRegistry registry) throws IOException {
    receiver = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    receiver.createContext(
        "/v1/logs",
        exchange -> {
          try (exchange) {
            batches.add(exchange.getRequestBody().readAllBytes());
            exchange.getResponseHeaders().set("Content-Type", "application/x-protobuf");
            exchange.sendResponseHeaders(200, -1);
          }
        });
    receiver.start();
    registry.add("management.logging.export.otlp.enabled", () -> true);
    registry.add(
        "management.opentelemetry.logging.export.otlp.endpoint",
        () -> "http://127.0.0.1:" + receiver.getAddress().getPort() + "/v1/logs");
    registry.add("management.tracing.export.enabled", () -> true);
    registry.add("management.tracing.export.otlp.enabled", () -> false);
  }

  @AfterAll
  static void stopReceiver() {
    receiver.stop(0);
  }

  @Test
  void should_ExportCorrelatedFailureWithoutPrivateData(
      @Autowired GlobalExceptionHandler handler, @Autowired Tracer tracer) throws Exception {
    var failure = new IllegalArgumentException("private-input", new Exception("private-cause"));
    failure.addSuppressed(new Exception("private-suppressed"));
    var span = tracer.nextSpan().name("logging-test").start();
    try (var scope = tracer.withSpan(span);
        var ignored = MDC.putCloseable("userId", "private-user")) {
      handler.handleUnexpected(failure, new ServletWebRequest(new MockHttpServletRequest()));
    } finally {
      span.end();
    }

    var batch = batches.poll(15, TimeUnit.SECONDS);
    assertThat(batch).isNotNull();
    assertThat(new String(batch, StandardCharsets.ISO_8859_1))
        .contains(
            GlobalExceptionHandler.class.getName(),
            "Unhandled exception: java.lang.IllegalArgumentException",
            "exception.stacktrace",
            "OtlpLoggingIntegrationTest.java:")
        .doesNotContain("private-");
    assertThat(HexFormat.of().formatHex(batch))
        .contains(span.context().traceId(), span.context().spanId());
  }
}

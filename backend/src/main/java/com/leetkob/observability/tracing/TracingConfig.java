package com.leetkob.observability.tracing;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporterBuilder;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.SdkTracerProviderBuilder;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import jakarta.annotation.PreDestroy;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures OpenTelemetry SDK with W3C TraceContext propagation and optional OTLP/HTTP export.
 *
 * <p>When {@code OTEL_EXPORTER_OTLP_ENDPOINT} is blank (e.g. unit/contract tests), spans are still
 * created and W3C {@code traceparent} headers are still propagated with zero outbound network
 * traffic.
 */
@Slf4j
@Configuration
public class TracingConfig {

  private SdkTracerProvider managedTracerProvider;

  @Bean
  @ConditionalOnMissingBean(OpenTelemetry.class)
  public OpenTelemetry openTelemetry(
      @Value("${leetkob.role:api}") String role,
      @Value("${leetkob.observability.otlp-endpoint:}") String otlpEndpoint,
      @Value("${leetkob.observability.otlp-headers:}") String otlpHeaders) {
    String serviceName = "leetkob-" + (role == null || role.isBlank() ? "api" : role.trim());
    Resource resource =
        Resource.getDefault()
            .merge(
                Resource.create(
                    Attributes.of(AttributeKey.stringKey("service.name"), serviceName)));

    SdkTracerProviderBuilder providerBuilder = SdkTracerProvider.builder().setResource(resource);

    if (otlpEndpoint != null && !otlpEndpoint.isBlank()) {
      String tracesUrl = normalizeTracesEndpoint(otlpEndpoint);
      OtlpHttpSpanExporterBuilder exporterBuilder =
          OtlpHttpSpanExporter.builder().setEndpoint(tracesUrl).setTimeout(Duration.ofSeconds(10));
      applyHeaders(exporterBuilder, otlpHeaders);
      providerBuilder.addSpanProcessor(
          BatchSpanProcessor.builder(exporterBuilder.build())
              .setScheduleDelay(Duration.ofSeconds(2))
              .build());
      log.info(
          "OpenTelemetry OTLP/HTTP trace exporter enabled for service={}, endpoint={}",
          serviceName,
          tracesUrl);
    } else {
      log.info(
          "OpenTelemetry SDK initialized in local propagation-only mode for service={} (OTEL_EXPORTER_OTLP_ENDPOINT blank)",
          serviceName);
    }

    this.managedTracerProvider = providerBuilder.build();
    return OpenTelemetrySdk.builder()
        .setTracerProvider(this.managedTracerProvider)
        .setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
        .build();
  }

  @Bean
  @ConditionalOnMissingBean(LeetKobTracer.class)
  public LeetKobTracer leetKobTracer(OpenTelemetry openTelemetry) {
    return new LeetKobTracer(openTelemetry);
  }

  @PreDestroy
  public void shutdown() {
    if (managedTracerProvider != null) {
      managedTracerProvider.close();
    }
  }

  static String normalizeTracesEndpoint(String rawEndpoint) {
    String trimmed = rawEndpoint.trim();
    while (trimmed.endsWith("/")) {
      trimmed = trimmed.substring(0, trimmed.length() - 1);
    }
    if (trimmed.endsWith("/v1/traces")) {
      return trimmed;
    }
    return trimmed + "/v1/traces";
  }

  private static void applyHeaders(
      OtlpHttpSpanExporterBuilder exporterBuilder, String otlpHeaders) {
    if (otlpHeaders == null || otlpHeaders.isBlank()) {
      return;
    }
    for (String pair : otlpHeaders.split(",")) {
      int eq = pair.indexOf('=');
      if (eq > 0 && eq < pair.length() - 1) {
        String key = pair.substring(0, eq).trim();
        String value = URLDecoder.decode(pair.substring(eq + 1).trim(), StandardCharsets.UTF_8);
        if (!key.isEmpty() && !value.isEmpty()) {
          exporterBuilder.addHeader(key, value);
        }
      }
    }
  }
}

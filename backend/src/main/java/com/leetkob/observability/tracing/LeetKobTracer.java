package com.leetkob.observability.tracing;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.TextMapGetter;
import io.opentelemetry.context.propagation.TextMapSetter;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Wrapper around OpenTelemetry {@link Tracer} and W3C {@code traceparent} propagation for
 * end-to-end distributed tracing across {@code leetkob-api} -> {@code judge_jobs} -> {@code
 * leetkob-worker} -> C++ Sandbox -> Hard Rules -> LLM -> DB verdict persistence.
 */
public class LeetKobTracer {

  public static final String INSTRUMENTATION_SCOPE = "com.leetkob.observability";

  private static final TextMapGetter<Map<String, String>> MAP_GETTER =
      new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(Map<String, String> carrier) {
          return carrier.keySet();
        }

        @Override
        public String get(Map<String, String> carrier, String key) {
          if (carrier == null || key == null) {
            return null;
          }
          String direct = carrier.get(key);
          if (direct != null) {
            return direct;
          }
          return carrier.get(key.toLowerCase());
        }
      };

  private static final TextMapSetter<Map<String, String>> MAP_SETTER =
      (carrier, key, value) -> {
        if (carrier != null && key != null && value != null) {
          carrier.put(key, value);
        }
      };

  private final OpenTelemetry openTelemetry;
  private final Tracer tracer;

  public LeetKobTracer(OpenTelemetry openTelemetry) {
    this.openTelemetry = openTelemetry != null ? openTelemetry : OpenTelemetry.noop();
    this.tracer = this.openTelemetry.getTracer(INSTRUMENTATION_SCOPE);
  }

  public static LeetKobTracer noop() {
    return new LeetKobTracer(OpenTelemetry.noop());
  }

  public SpanBuilder spanBuilder(String spanName) {
    return tracer.spanBuilder(spanName);
  }

  /**
   * Extracts a W3C {@code traceparent} header into an OpenTelemetry {@link Context}. Returns {@link
   * Context#root()} when the header is missing or malformed.
   */
  public Context extractParentContext(String traceparent) {
    if (traceparent == null || traceparent.isBlank()) {
      return Context.root();
    }
    Map<String, String> carrier = Map.of("traceparent", traceparent.trim());
    return openTelemetry
        .getPropagators()
        .getTextMapPropagator()
        .extract(Context.root(), carrier, MAP_GETTER);
  }

  /**
   * Serializes the given {@link Span} into a W3C {@code traceparent} header string ({@code
   * 00-<32-hex-traceId>-<16-hex-spanId>-<flags>}) for storage in {@code judge_jobs.trace_parent}.
   */
  public String injectTraceparent(Span span) {
    if (span == null || !span.getSpanContext().isValid()) {
      return null;
    }
    Map<String, String> carrier = new HashMap<>();
    Context contextWithSpan = Context.root().with(span);
    openTelemetry
        .getPropagators()
        .getTextMapPropagator()
        .inject(contextWithSpan, carrier, MAP_SETTER);
    String injected = carrier.get("traceparent");
    if (injected != null && !injected.isBlank()) {
      return injected;
    }
    return "00-"
        + span.getSpanContext().getTraceId()
        + "-"
        + span.getSpanContext().getSpanId()
        + "-"
        + span.getSpanContext().getTraceFlags().asHex();
  }

  /**
   * Records a {@code queue_wait} span representing the exact time a job spent waiting in {@code
   * judge_jobs} between HTTP enqueue and Worker claim.
   */
  public void recordQueueWaitSpan(
      Context parentContext,
      Instant enqueuedAt,
      Instant claimedAt,
      int submissionId,
      int labId,
      long jobId) {
    if (enqueuedAt == null || claimedAt == null) {
      return;
    }
    Instant safeEnd = claimedAt.isBefore(enqueuedAt) ? enqueuedAt : claimedAt;
    Span queueWaitSpan =
        tracer
            .spanBuilder("queue_wait")
            .setParent(parentContext != null ? parentContext : Context.root())
            .setSpanKind(SpanKind.INTERNAL)
            .setStartTimestamp(enqueuedAt)
            .setAttribute(AttributeKey.longKey("submission.id"), (long) submissionId)
            .setAttribute(AttributeKey.longKey("lab.id"), (long) labId)
            .setAttribute(AttributeKey.longKey("job.id"), jobId)
            .startSpan();
    queueWaitSpan.end(safeEnd);
  }
}

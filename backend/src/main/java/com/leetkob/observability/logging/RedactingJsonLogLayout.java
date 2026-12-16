package com.leetkob.observability.logging;

import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.LayoutBase;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Single-line structured JSON Logback layout for {@code leetkob-api} and {@code leetkob-worker}.
 *
 * <p>Emits {@code time}, {@code level}, {@code service}, {@code traceId}, {@code spanId}, {@code
 * submissionId}, {@code labId}, {@code jobId}, {@code logger}, {@code thread}, {@code message}, and
 * optional {@code exception}, with all text passed through {@link LogRedactor}.
 */
public class RedactingJsonLogLayout extends LayoutBase<ILoggingEvent> {

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  private final ThrowableProxyConverter throwableConverter = new ThrowableProxyConverter();
  private String serviceName = "leetkob-api";

  public void setServiceName(String serviceName) {
    if (serviceName != null && !serviceName.isBlank()) {
      this.serviceName = serviceName.trim();
    }
  }

  public String getServiceName() {
    return serviceName;
  }

  @Override
  public void start() {
    throwableConverter.start();
    super.start();
  }

  @Override
  public void stop() {
    throwableConverter.stop();
    super.stop();
  }

  @Override
  public String doLayout(ILoggingEvent event) {
    Map<String, Object> record = new LinkedHashMap<>();
    record.put("time", Instant.ofEpochMilli(event.getTimeStamp()).toString());
    record.put("level", event.getLevel() != null ? event.getLevel().toString() : "INFO");
    record.put("service", serviceName);

    Map<String, String> mdc = event.getMDCPropertyMap();
    if (mdc != null && !mdc.isEmpty()) {
      putIfPresent(record, "traceId", mdc.get("traceId"));
      putIfPresent(record, "spanId", mdc.get("spanId"));
      putIfPresent(record, "submissionId", mdc.get("submissionId"));
      putIfPresent(record, "labId", mdc.get("labId"));
      putIfPresent(record, "jobId", mdc.get("jobId"));
    }

    record.put("logger", event.getLoggerName());
    record.put("thread", event.getThreadName());
    record.put("message", LogRedactor.redact(event.getFormattedMessage()));

    if (event.getThrowableProxy() != null) {
      String stackTrace = throwableConverter.convert(event);
      if (stackTrace != null && !stackTrace.isBlank()) {
        record.put("exception", LogRedactor.redact(stackTrace.trim()));
      }
    }

    try {
      return OBJECT_MAPPER.writeValueAsString(record) + System.lineSeparator();
    } catch (JsonProcessingException ex) {
      return "{\"time\":\""
          + Instant.ofEpochMilli(event.getTimeStamp())
          + "\",\"level\":\"ERROR\",\"service\":\""
          + serviceName
          + "\",\"message\":\"Failed to serialize log record\"}"
          + System.lineSeparator();
    }
  }

  private static void putIfPresent(Map<String, Object> target, String key, String value) {
    if (value != null && !value.isBlank()) {
      target.put(key, LogRedactor.redact(value.trim()));
    }
  }
}

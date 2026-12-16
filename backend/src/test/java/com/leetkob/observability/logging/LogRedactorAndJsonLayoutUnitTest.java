package com.leetkob.observability.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class LogRedactorAndJsonLayoutUnitTest {

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  @Test
  void redactsApiKeysSecretsAndAuthorizationHeaders() {
    String syntheticGroqKey = "gsk_" + "syntheticKeyPartOne123" + "PartTwo456";
    String syntheticOpenAiKey = "sk-" + "syntheticOpenAiPart123" + "PartTwo456";
    String syntheticJwt = "eyJhbGciOiJIUzI1NiJ9" + ".eyJzdWIiOiJ0ZXN0In0" + ".sig1234567890";

    String raw =
        "MODEL_API_KEY="
            + syntheticGroqKey
            + " backup="
            + syntheticOpenAiKey
            + " JWT_SECRET=super_secret_jwt_signing_key_123456"
            + " Authorization: Bearer "
            + syntheticJwt;

    String sanitized = LogRedactor.redact(raw);

    assertThat(sanitized).doesNotContain(syntheticGroqKey);
    assertThat(sanitized).doesNotContain(syntheticOpenAiKey);
    assertThat(sanitized).doesNotContain("super_secret_jwt_signing_key_123456");
    assertThat(sanitized).doesNotContain(syntheticJwt);
    assertThat(sanitized).contains(LogRedactor.REDACTED_API_KEY);
    assertThat(sanitized).contains(LogRedactor.REDACTED_SECRET);
    assertThat(sanitized).contains(LogRedactor.REDACTED_TOKEN);
  }

  @Test
  void redactsStudentPiiAndRawPrompts() {
    String raw =
        "studentName=\"Nguyen Van An\", mssv=23120197, email=23120197@student.hcmus.edu.vn, "
            + "sanitizedPrompt=Check C++ submission for Tra Van Sy 23120197";

    String sanitized = LogRedactor.redact(raw);

    assertThat(sanitized).doesNotContain("Nguyen Van An");
    assertThat(sanitized).doesNotContain("Tra Van Sy");
    assertThat(sanitized).doesNotContain("23120197");
    assertThat(sanitized).doesNotContain("student.hcmus.edu.vn");
    assertThat(sanitized).contains(LogRedactor.REDACTED_PII);
    assertThat(sanitized).contains(LogRedactor.REDACTED_EMAIL);
    assertThat(sanitized).contains(LogRedactor.REDACTED_PROMPT);
  }

  @Test
  void jsonLayoutEmitsStructuredFieldsAndRedactsMessageAndException() throws Exception {
    LoggerContext context = new LoggerContext();
    Logger logger = context.getLogger("com.leetkob.worker.JudgeWorker");
    RedactingJsonLogLayout layout = new RedactingJsonLogLayout();
    layout.setContext(context);
    layout.setServiceName("leetkob-worker");
    layout.start();

    String syntheticGroqKey = "gsk_" + "layoutTestKeyValue1234" + "567890";

    MDC.put(RequestLoggingMdcFilter.MDC_TRACE_ID, "4bf92f3577b34da6a3ce929d0e0e4736");
    MDC.put(RequestLoggingMdcFilter.MDC_SUBMISSION_ID, "42");
    try {
      RuntimeException boom =
          new RuntimeException("Upstream failed with Authorization: Bearer " + syntheticGroqKey);
      LoggingEvent event =
          new LoggingEvent(
              Logger.FQCN,
              logger,
              Level.ERROR,
              "Judge failed for studentName=Le Van B mssv=23120199 key=" + syntheticGroqKey,
              boom,
              null);
      event.setMDCPropertyMap(MDC.getCopyOfContextMap());

      String jsonLine = layout.doLayout(event);
      JsonNode node = OBJECT_MAPPER.readTree(jsonLine);

      assertThat(node.get("level").asText()).isEqualTo("ERROR");
      assertThat(node.get("time").asText()).isNotBlank();
      assertThat(node.get("service").asText()).isEqualTo("leetkob-worker");
      assertThat(node.get("traceId").asText()).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
      assertThat(node.get("submissionId").asText()).isEqualTo("42");
      assertThat(node.get("message").asText())
          .doesNotContain(syntheticGroqKey)
          .doesNotContain("Le Van B")
          .doesNotContain("23120199");
      assertThat(node.get("exception").asText()).doesNotContain(syntheticGroqKey);
    } finally {
      MDC.clear();
      layout.stop();
    }
  }

  @Test
  void extractsW3cTraceIdFromValidTraceparentOrGenerates32HexTraceId() {
    String extracted =
        RequestLoggingMdcFilter.extractOrGenerateTraceId(
            "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01");
    assertThat(extracted).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");

    String generated = RequestLoggingMdcFilter.extractOrGenerateTraceId("invalid-header");
    assertThat(generated).matches("^[0-9a-f]{32}$");
  }
}

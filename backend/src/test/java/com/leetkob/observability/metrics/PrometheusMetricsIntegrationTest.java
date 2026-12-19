package com.leetkob.observability.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.leetkob.checker.CheckerConstants;
import com.leetkob.checker.LlmCallRecord;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PrometheusMetricsIntegrationTest {

  @LocalServerPort private int port;

  @Autowired private LeetKobMetrics leetKobMetrics;

  @Test
  void prometheusEndpointExposesAllEightRequiredMetricGroupsAndUpdatesOnEvents() throws Exception {
    HttpClient client = HttpClient.newHttpClient();

    // Hit an API endpoint first so http_server_requests_seconds_* is populated.
    HttpRequest versionRequest =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v1/version"))
            .GET()
            .build();
    HttpResponse<String> versionResponse =
        client.send(versionRequest, HttpResponse.BodyHandlers.ofString());
    assertThat(versionResponse.statusCode()).isEqualTo(200);

    // Record sample judge duration, LLM calls (success/error/timeout), and verdict.
    leetKobMetrics.recordJudgeDuration("AC", Duration.ofMillis(1250));
    leetKobMetrics.recordLlmCall(
        LlmCallRecord.builder()
            .constraintId("C1")
            .provider("groq")
            .model("openai/gpt-oss-120b")
            .latencyMs(420)
            .costUsd(new BigDecimal("0.0005"))
            .verdict(CheckerConstants.VERDICT_PASS)
            .build());
    leetKobMetrics.recordLlmCall(
        LlmCallRecord.builder()
            .constraintId("C2")
            .provider("groq")
            .model("openai/gpt-oss-120b")
            .latencyMs(30000)
            .costUsd(BigDecimal.ZERO)
            .verdict(CheckerConstants.VERDICT_UNSURE)
            .guardrailReason(CheckerConstants.REASON_TIMEOUT)
            .build());
    leetKobMetrics.recordLlmCall(
        LlmCallRecord.builder()
            .constraintId("C3")
            .provider("groq")
            .model("openai/gpt-oss-120b")
            .latencyMs(500)
            .costUsd(BigDecimal.ZERO)
            .verdict(CheckerConstants.VERDICT_UNSURE)
            .guardrailReason(CheckerConstants.REASON_PROVIDER_ERROR)
            .build());
    leetKobMetrics.recordVerdict(CheckerConstants.VERDICT_UNSURE);

    HttpRequest metricsRequest =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/actuator/prometheus"))
            .GET()
            .build();
    HttpResponse<String> metricsResponse =
        client.send(metricsRequest, HttpResponse.BodyHandlers.ofString());

    assertThat(metricsResponse.statusCode()).isEqualTo(200);
    String body = metricsResponse.body();

    // 1. HTTP request rate & errors
    assertThat(body).contains("http_server_requests_seconds_count");
    // 2. Queue depth & active worker jobs (saturation detection follow-up)
    assertThat(body).contains("leetkob_queue_depth");
    assertThat(body).contains("leetkob_worker_active_jobs");
    // 3. Oldest queued job age
    assertThat(body).contains("leetkob_queue_oldest_job_age_seconds");
    // 4. Judge duration
    assertThat(body).contains("leetkob_judge_duration_seconds_count");
    assertThat(body).contains("leetkob_judge_duration_seconds_bucket");
    // 5. LLM calls classified by success/error/timeout
    assertThat(body).contains("leetkob_llm_calls_total");
    assertThat(body).contains("outcome=\"success\"");
    assertThat(body).contains("outcome=\"error\"");
    assertThat(body).contains("outcome=\"timeout\"");
    // 6. LLM latency
    assertThat(body).contains("leetkob_llm_latency_seconds_count");
    // 7. Verdict unsure ratio
    assertThat(body).contains("leetkob_verdict_unsure_ratio");
    // 8. LLM spend vs cap
    assertThat(body).contains("leetkob_llm_spend_usd");
    assertThat(body).contains("leetkob_llm_cap_usd");
  }
}

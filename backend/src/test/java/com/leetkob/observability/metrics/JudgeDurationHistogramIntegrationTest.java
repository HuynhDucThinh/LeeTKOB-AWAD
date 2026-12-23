package com.leetkob.observability.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class JudgeDurationHistogramIntegrationTest {

  @LocalServerPort private int port;

  @Autowired private LeetKobMetrics leetKobMetrics;

  @Test
  void histogramResolvesDurationsAroundAndFarAboveTheSixtySecondSlo() throws Exception {
    // p95 of load test run 2; it used to be reported as 30 s because buckets stopped there.
    leetKobMetrics.recordJudgeDuration("AC", Duration.ofMillis(487_619));

    HttpResponse<String> response =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + "/actuator/prometheus"))
                    .GET()
                    .build(),
                HttpResponse.BodyHandlers.ofString());

    List<Double> upperBounds =
        Pattern.compile("leetkob_judge_duration_seconds_bucket\\{[^}]*le=\"([0-9.]+)\"")
            .matcher(response.body())
            .results()
            .map(match -> Double.valueOf(match.group(1)))
            .toList();

    assertThat(upperBounds).contains(60.0);
    assertThat(upperBounds).anyMatch(bound -> bound > 487.619 && bound < 700);
  }
}

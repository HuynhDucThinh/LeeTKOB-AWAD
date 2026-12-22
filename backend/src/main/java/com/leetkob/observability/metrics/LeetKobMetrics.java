package com.leetkob.observability.metrics;

import com.leetkob.checker.CheckerConstants;
import com.leetkob.checker.LlmCallRecord;
import com.leetkob.repository.JudgeJobRepository;
import com.leetkob.repository.LabRepository;
import com.leetkob.repository.LlmCallLogRepository;
import com.leetkob.repository.ReviewItemRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Registers and records Prometheus/Micrometer metrics for LeeTKOB observability (PA#5 Criterion 3):
 *
 * <ul>
 *   <li>{@code http_server_requests_seconds_*} (built-in Spring Boot Actuator HTTP metrics)
 *   <li>{@code leetkob_queue_depth}
 *   <li>{@code leetkob_queue_oldest_job_age_seconds}
 *   <li>{@code leetkob_judge_duration_seconds}
 *   <li>{@code leetkob_llm_calls_total} (tagged by {@code outcome}: success / error / timeout)
 *   <li>{@code leetkob_llm_latency_seconds}
 *   <li>{@code leetkob_verdict_unsure_ratio} (plus {@code leetkob_verdicts_total})
 *   <li>{@code leetkob_llm_spend_usd} vs {@code leetkob_llm_cap_usd}
 * </ul>
 */
@Slf4j
@Component
public class LeetKobMetrics {

  /** The SLO: a submission gets its final result within this time. */
  static final Duration JUDGE_DURATION_SLO = Duration.ofSeconds(60);

  /**
   * Micrometer drops histogram buckets above 30 s by default, which pinned p95 at 30 s during the
   * 80-submission load tests while the real value was above 480 s.
   */
  static final Duration JUDGE_DURATION_MAX = Duration.ofMinutes(20);

  static final Duration LLM_LATENCY_MAX = Duration.ofMinutes(5);

  public static final String OUTCOME_SUCCESS = "success";
  public static final String OUTCOME_ERROR = "error";
  public static final String OUTCOME_TIMEOUT = "timeout";

  private final MeterRegistry meterRegistry;
  private final JudgeJobRepository judgeJobRepository;
  private final LlmCallLogRepository llmCallLogRepository;
  private final LabRepository labRepository;
  private final ReviewItemRepository reviewItemRepository;

  public LeetKobMetrics(
      MeterRegistry meterRegistry,
      JudgeJobRepository judgeJobRepository,
      LlmCallLogRepository llmCallLogRepository,
      LabRepository labRepository,
      ReviewItemRepository reviewItemRepository) {
    this.meterRegistry = meterRegistry;
    this.judgeJobRepository = judgeJobRepository;
    this.llmCallLogRepository = llmCallLogRepository;
    this.labRepository = labRepository;
    this.reviewItemRepository = reviewItemRepository;

    registerGauges();
    preRegisterCountersAndTimers();
  }

  private void registerGauges() {
    Gauge.builder("leetkob.queue.depth", this, LeetKobMetrics::queryQueueDepth)
        .description("Number of judge jobs currently waiting in queued state")
        .register(meterRegistry);

    Gauge.builder("leetkob.worker.active.jobs", this, LeetKobMetrics::queryActiveWorkerJobs)
        .description("Number of judge jobs currently executing in running state across workers")
        .register(meterRegistry);

    Gauge.builder(
            "leetkob.queue.oldest.job.age.seconds",
            this,
            LeetKobMetrics::queryOldestQueuedJobAgeSec)
        .description("Age in seconds of the oldest queued judge job (0 when queue is empty)")
        .register(meterRegistry);

    Gauge.builder("leetkob.verdict.unsure.ratio", this, LeetKobMetrics::queryUnsureRatio)
        .description("Share of review verdicts classified as unsure (0.0 to 1.0)")
        .register(meterRegistry);

    Gauge.builder("leetkob.llm.spend.usd", this, LeetKobMetrics::queryTotalLlmSpendUsd)
        .description("Total recorded LLM spend across all labs in USD")
        .register(meterRegistry);

    Gauge.builder("leetkob.llm.cap.usd", this, LeetKobMetrics::queryTotalLlmCapUsd)
        .description("Total configured LLM cost cap across all labs in USD")
        .register(meterRegistry);
  }

  private void preRegisterCountersAndTimers() {
    timerForJudgeDuration("AC");
    counterForLlmCalls(OUTCOME_SUCCESS);
    counterForLlmCalls(OUTCOME_ERROR);
    counterForLlmCalls(OUTCOME_TIMEOUT);
    timerForLlmLatency(OUTCOME_SUCCESS);
    counterForVerdict(CheckerConstants.VERDICT_PASS);
    counterForVerdict(CheckerConstants.VERDICT_VIOLATION);
    counterForVerdict(CheckerConstants.VERDICT_UNSURE);
  }

  public void recordJudgeDuration(String finalStatus, Duration duration) {
    if (duration == null || duration.isNegative()) {
      return;
    }
    String safeStatus = (finalStatus == null || finalStatus.isBlank()) ? "UNKNOWN" : finalStatus;
    timerForJudgeDuration(safeStatus).record(duration);
  }

  public void recordLlmCall(LlmCallRecord record) {
    if (record == null) {
      return;
    }
    String outcome = classifyLlmOutcome(record);
    counterForLlmCalls(outcome).increment();
    int latencyMs = Math.max(record.latencyMs(), 0);
    timerForLlmLatency(outcome).record(Duration.ofMillis(latencyMs));
  }

  public void recordVerdict(String verdict) {
    if (verdict == null || verdict.isBlank()) {
      return;
    }
    counterForVerdict(verdict.trim().toLowerCase()).increment();
  }

  public static String classifyLlmOutcome(LlmCallRecord record) {
    if (record == null) {
      return OUTCOME_ERROR;
    }
    String reason = record.guardrailReason();
    if (CheckerConstants.REASON_TIMEOUT.equals(reason)) {
      return OUTCOME_TIMEOUT;
    }
    if (CheckerConstants.REASON_PROVIDER_ERROR.equals(reason)) {
      return OUTCOME_ERROR;
    }
    return OUTCOME_SUCCESS;
  }

  private Timer timerForJudgeDuration(String status) {
    return Timer.builder("leetkob.judge.duration")
        .description("End-to-end submission judge duration from enqueue to final verdict")
        .tag("status", status)
        .publishPercentileHistogram(true)
        .serviceLevelObjectives(JUDGE_DURATION_SLO)
        .maximumExpectedValue(JUDGE_DURATION_MAX)
        .register(meterRegistry);
  }

  private Counter counterForLlmCalls(String outcome) {
    return Counter.builder("leetkob.llm.calls")
        .description("Total LLM constraint check calls classified by outcome")
        .tag("outcome", outcome)
        .register(meterRegistry);
  }

  private Timer timerForLlmLatency(String outcome) {
    return Timer.builder("leetkob.llm.latency")
        .description("Latency of individual LLM constraint check calls")
        .tag("outcome", outcome)
        .publishPercentileHistogram(true)
        .maximumExpectedValue(LLM_LATENCY_MAX)
        .register(meterRegistry);
  }

  private Counter counterForVerdict(String verdict) {
    return Counter.builder("leetkob.verdicts")
        .description("Total constraint verdicts recorded by verdict type")
        .tag("verdict", verdict)
        .register(meterRegistry);
  }

  double queryQueueDepth() {
    try {
      return judgeJobRepository.countByStatus("queued");
    } catch (Exception ex) {
      log.debug("Failed to query queue depth metric: {}", ex.getMessage());
      return 0.0;
    }
  }

  double queryActiveWorkerJobs() {
    try {
      return judgeJobRepository.countByStatus("running");
    } catch (Exception ex) {
      log.debug("Failed to query active worker jobs metric: {}", ex.getMessage());
      return 0.0;
    }
  }

  double queryOldestQueuedJobAgeSec() {
    try {
      Optional<OffsetDateTime> oldest = judgeJobRepository.findOldestQueuedJobCreatedAt();
      if (oldest.isEmpty()) {
        return 0.0;
      }
      long ageMs = Duration.between(oldest.get(), OffsetDateTime.now()).toMillis();
      return Math.max(ageMs, 0L) / 1000.0;
    } catch (Exception ex) {
      log.debug("Failed to query oldest queued job age metric: {}", ex.getMessage());
      return 0.0;
    }
  }

  double queryUnsureRatio() {
    try {
      long total = reviewItemRepository.count();
      if (total <= 0) {
        return 0.0;
      }
      long unsure = reviewItemRepository.countByVerdict(CheckerConstants.VERDICT_UNSURE);
      return (double) unsure / (double) total;
    } catch (Exception ex) {
      log.debug("Failed to query unsure verdict ratio metric: {}", ex.getMessage());
      return 0.0;
    }
  }

  double queryTotalLlmSpendUsd() {
    try {
      BigDecimal spent = llmCallLogRepository.sumTotalCostUsd();
      return spent != null ? spent.doubleValue() : 0.0;
    } catch (Exception ex) {
      log.debug("Failed to query total LLM spend metric: {}", ex.getMessage());
      return 0.0;
    }
  }

  double queryTotalLlmCapUsd() {
    try {
      BigDecimal cap = labRepository.sumTotalCostCapUsd();
      return cap != null ? cap.doubleValue() : 0.0;
    } catch (Exception ex) {
      log.debug("Failed to query total LLM cap metric: {}", ex.getMessage());
      return 0.0;
    }
  }
}

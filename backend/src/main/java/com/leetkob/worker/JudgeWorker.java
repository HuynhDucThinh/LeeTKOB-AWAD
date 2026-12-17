package com.leetkob.worker;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leetkob.checker.CheckPipelineResult;
import com.leetkob.checker.CheckRequest;
import com.leetkob.checker.ConstraintCheckPipeline;
import com.leetkob.checker.ConstraintSpec;
import com.leetkob.checker.ConstraintVerdictResult;
import com.leetkob.checker.LlmCallRecord;
import com.leetkob.domain.ReviewQueueSampler;
import com.leetkob.dto.submission.JudgeStatusSseEvent;
import com.leetkob.entity.CountedSubmission;
import com.leetkob.entity.JudgeJob;
import com.leetkob.entity.Lab;
import com.leetkob.entity.LabConstraint;
import com.leetkob.entity.LabTest;
import com.leetkob.entity.LlmCallLog;
import com.leetkob.entity.ReviewItem;
import com.leetkob.entity.Submission;
import com.leetkob.entity.User;
import com.leetkob.entity.id.ReviewItemId;
import com.leetkob.observability.logging.RequestLoggingMdcFilter;
import com.leetkob.observability.metrics.LeetKobMetrics;
import com.leetkob.observability.tracing.LeetKobTracer;
import com.leetkob.repository.CountedSubmissionRepository;
import com.leetkob.repository.JudgeJobRepository;
import com.leetkob.repository.LabConstraintRepository;
import com.leetkob.repository.LabTestRepository;
import com.leetkob.repository.LlmCallLogRepository;
import com.leetkob.repository.ReviewItemRepository;
import com.leetkob.repository.SubmissionRepository;
import com.leetkob.sandbox.SandboxRunResult;
import com.leetkob.sandbox.SandboxRunner;
import com.leetkob.sandbox.TestCaseSpec;
import com.leetkob.service.SubmissionEventBroadcaster;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Trình điều phối chấm bài bất đồng bộ (Separate Judge Worker - Q1 Exact-Once).
 *
 * <p>Quy trình thực thi gồm các bước chính:
 *
 * <ol>
 *   <li>Quét hàng đợi {@code judge_jobs} với cơ chế khóa hàng {@code FOR UPDATE SKIP LOCKED}.
 *   <li>Đổi trạng thái sang {@code running} để chống trùng lặp tiến trình.
 *   <li>Thu thập test cases và chuyển mã nguồn cho {@link SandboxRunner} (C++ Sandbox).
 *   <li>Nếu Sandbox chạy thành công (AC), chuyển mã nguồn cho {@link ConstraintCheckPipeline} để
 *       kiểm tra ràng buộc.
 *   <li>Lưu điểm chức năng (tuyệt đối không tự trừ điểm trước khi TA duyệt — Syllabus Rule), ghi
 *       {@code llm_call_logs}, áp dụng {@link ReviewQueueSampler} (H1) để lưu {@code review_items},
 *       đồng bộ {@code counted_submissions} và đánh dấu {@code judge_jobs} hoàn tất trong cùng 1
 *       giao dịch nguyên tử.
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JudgeWorker {

  private final JudgeJobRepository judgeJobRepository;
  private final SubmissionRepository submissionRepository;
  private final LabTestRepository labTestRepository;
  private final LabConstraintRepository labConstraintRepository;
  private final CountedSubmissionRepository countedSubmissionRepository;
  private final ReviewItemRepository reviewItemRepository;
  private final LlmCallLogRepository llmCallLogRepository;
  private final ReviewQueueSampler reviewQueueSampler;
  private final SandboxRunner sandboxRunner;
  private final ConstraintCheckPipeline constraintCheckPipeline;
  private final SubmissionEventBroadcaster submissionEventBroadcaster;
  private final ObjectMapper objectMapper;
  private final TransactionTemplate transactionTemplate;

  @Autowired(required = false)
  private LeetKobMetrics leetKobMetrics;

  @Autowired(required = false)
  private LeetKobTracer leetKobTracer;

  @Value("${leetkob.role:all}")
  private String leetkobRole;

  @Value("${leetkob.checker.model-off:${MODEL_OFF:false}}")
  private String modelOffRaw = "false";

  @Value("${leetkob.worker.concurrency:${LEETKOB_WORKER_CONCURRENCY:2}}")
  private int workerConcurrency = 2;

  @Getter @Setter private long pollingIntervalMs = 250;

  @Getter private final AtomicBoolean running = new AtomicBoolean(false);

  private final List<Thread> workerLoopThreads = new ArrayList<>();

  @PostConstruct
  public void init() {
    if ("worker".equalsIgnoreCase(leetkobRole) || "all".equalsIgnoreCase(leetkobRole)) {
      int effectiveConcurrency = resolveWorkerConcurrency();
      log.info(
          "JudgeWorker background loop enabled for role={}, concurrency={}, sandboxRunner={}",
          leetkobRole,
          effectiveConcurrency,
          sandboxRunner.getClass().getSimpleName());
      startWorkerLoop();
    } else {
      log.info("JudgeWorker background loop disabled for role={} (API-only mode)", leetkobRole);
    }
  }

  @PreDestroy
  public void stop() {
    stopWorkerLoop();
  }

  private int resolveWorkerConcurrency() {
    return Math.max(1, Math.min(8, workerConcurrency));
  }

  /** Khởi động vòng lặp Adaptive Polling với pool luồng song song (SKIP LOCKED). */
  public synchronized void startWorkerLoop() {
    if (running.compareAndSet(false, true)) {
      int effectiveConcurrency = resolveWorkerConcurrency();
      workerLoopThreads.clear();
      for (int i = 1; i <= effectiveConcurrency; i++) {
        final String threadName = "judge-worker-" + i;
        Thread thread =
            new Thread(
                () -> {
                  log.info(
                      "JudgeWorker thread {} started with role={} (concurrency={})",
                      threadName,
                      leetkobRole,
                      effectiveConcurrency);
                  while (running.get()) {
                    try {
                      boolean processed = processNextJob();
                      if (!processed) {
                        Thread.sleep(pollingIntervalMs);
                      }
                    } catch (InterruptedException e) {
                      Thread.currentThread().interrupt();
                      break;
                    } catch (Exception ex) {
                      log.error(
                          "Unhandled exception in JudgeWorker thread {}: {}",
                          threadName,
                          ex.getMessage(),
                          ex);
                      try {
                        Thread.sleep(pollingIntervalMs);
                      } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                      }
                    }
                  }
                  log.info("JudgeWorker thread {} terminated.", threadName);
                },
                threadName);
        thread.setDaemon(true);
        thread.start();
        workerLoopThreads.add(thread);
      }
    }
  }

  /** Dừng toàn bộ luồng ngầm của Worker. */
  public synchronized void stopWorkerLoop() {
    if (running.compareAndSet(true, false)) {
      for (Thread thread : workerLoopThreads) {
        thread.interrupt();
      }
      for (Thread thread : workerLoopThreads) {
        try {
          thread.join(2000);
        } catch (InterruptedException ignored) {
          Thread.currentThread().interrupt();
        }
      }
      workerLoopThreads.clear();
    }
  }

  /** Dữ liệu job đã khóa để chuyển sang thực thi Sandbox ngoài giao dịch DB. */
  private record ClaimedJob(
      long jobId,
      int submissionId,
      int labId,
      String traceId,
      String traceParent,
      Instant jobCreatedAt,
      Instant jobClaimedAt,
      String labStatementMd,
      BigDecimal labCostCapUsd,
      java.util.UUID studentId,
      String studentEmail,
      String studentFullName,
      String sourceCode,
      List<TestCaseSpec> testSpecs,
      JudgeStatusSseEvent runningEvent) {}

  /**
   * Bốc và xử lý 1 job kế tiếp từ hàng đợi:
   *
   * <ol>
   *   <li>Transaction 1: Khóa job {@code FOR UPDATE SKIP LOCKED}, chuyển {@code running}, commit và
   *       phát sự kiện SSE {@code running}.
   *   <li>Ngoài DB Transaction: Chạy {@link SandboxRunner} (tránh giữ kết nối DB trong lúc chạy
   *       Docker).
   *   <li>Transaction 2: Kiểm tra ràng buộc (nếu AC), lưu kết quả nguyên tử, commit và phát sự kiện
   *       SSE cuối cùng.
   * </ol>
   *
   * @return {@code true} nếu có job được xử lý; {@code false} nếu hàng đợi rỗng.
   */
  public boolean processNextJob() {
    ClaimedJob claimed = transactionTemplate.execute(status -> claimNextJob());
    if (claimed == null) {
      return false;
    }

    LeetKobTracer tracer = leetKobTracer != null ? leetKobTracer : LeetKobTracer.noop();
    Context parentContext = tracer.extractParentContext(claimed.traceParent());
    tracer.recordQueueWaitSpan(
        parentContext,
        claimed.jobCreatedAt(),
        claimed.jobClaimedAt(),
        claimed.submissionId(),
        claimed.labId(),
        claimed.jobId());

    Span workerClaimSpan =
        tracer
            .spanBuilder("worker_claim")
            .setParent(parentContext)
            .setSpanKind(SpanKind.CONSUMER)
            .setAttribute("submission.id", (long) claimed.submissionId())
            .setAttribute("lab.id", (long) claimed.labId())
            .setAttribute("job.id", claimed.jobId())
            .startSpan();

    MDC.put(RequestLoggingMdcFilter.MDC_SUBMISSION_ID, String.valueOf(claimed.submissionId()));
    MDC.put(RequestLoggingMdcFilter.MDC_LAB_ID, String.valueOf(claimed.labId()));
    MDC.put(RequestLoggingMdcFilter.MDC_JOB_ID, String.valueOf(claimed.jobId()));
    String resolvedTraceId =
        workerClaimSpan.getSpanContext().isValid()
            ? workerClaimSpan.getSpanContext().getTraceId()
            : claimed.traceId();
    if (resolvedTraceId != null && !resolvedTraceId.isBlank()) {
      MDC.put(RequestLoggingMdcFilter.MDC_TRACE_ID, resolvedTraceId);
    }
    if (workerClaimSpan.getSpanContext().isValid()) {
      MDC.put("spanId", workerClaimSpan.getSpanContext().getSpanId());
    }

    try (Scope ignored = workerClaimSpan.makeCurrent()) {
      submissionEventBroadcaster.publish(claimed.runningEvent());

      SandboxRunResult sandboxResult = executeSandboxWithSpan(tracer, claimed);

      // Chạy Hard Rules + LLM ngoài DB transaction để không giữ kết nối PostgreSQL trong lúc
      // chờ HTTP LLM hoặc pacing/retry-after (tránh nghẽn HikariCP khi chạy đa luồng).
      CheckPipelineResult pipelineResult =
          "AC".equalsIgnoreCase(sandboxResult.judgeStatus())
              ? evaluateConstraintsOutsideTx(claimed)
              : null;

      JudgeStatusSseEvent finalEvent =
          transactionTemplate.execute(
              status -> completeJob(claimed, sandboxResult, pipelineResult));
      submissionEventBroadcaster.publish(finalEvent);
      return true;
    } catch (RuntimeException ex) {
      workerClaimSpan.recordException(ex);
      workerClaimSpan.setStatus(StatusCode.ERROR, ex.getMessage());
      throw ex;
    } finally {
      workerClaimSpan.end();
      MDC.remove(RequestLoggingMdcFilter.MDC_SUBMISSION_ID);
      MDC.remove(RequestLoggingMdcFilter.MDC_LAB_ID);
      MDC.remove(RequestLoggingMdcFilter.MDC_JOB_ID);
      MDC.remove(RequestLoggingMdcFilter.MDC_TRACE_ID);
      MDC.remove("spanId");
    }
  }

  private SandboxRunResult executeSandboxWithSpan(LeetKobTracer tracer, ClaimedJob claimed) {
    Span sandboxSpan =
        tracer
            .spanBuilder("sandbox_execute")
            .setSpanKind(SpanKind.INTERNAL)
            .setAttribute("submission.id", (long) claimed.submissionId())
            .setAttribute("lab.id", (long) claimed.labId())
            .setAttribute("sandbox.runner", sandboxRunner.getClass().getSimpleName())
            .startSpan();
    try (Scope ignored = sandboxSpan.makeCurrent()) {
      SandboxRunResult result =
          sandboxRunner.compileAndRun(claimed.sourceCode(), claimed.testSpecs());
      if (result != null) {
        if (result.judgeStatus() != null) {
          sandboxSpan.setAttribute("sandbox.judge_status", result.judgeStatus());
        }
        sandboxSpan.setAttribute("sandbox.passed_tests", (long) result.passedTests());
        sandboxSpan.setAttribute("sandbox.total_tests", (long) result.totalTests());
        if (result.executionTimeMs() != null) {
          sandboxSpan.setAttribute(
              "sandbox.execution_time_ms", result.executionTimeMs().longValue());
        }
      }
      return result;
    } catch (RuntimeException ex) {
      sandboxSpan.recordException(ex);
      sandboxSpan.setStatus(StatusCode.ERROR, ex.getMessage());
      throw ex;
    } finally {
      sandboxSpan.end();
    }
  }

  /** Transaction 1: Khóa và nhận 1 job đang chờ, đổi trạng thái sang running rồi commit ngay. */
  private ClaimedJob claimNextJob() {
    Optional<JudgeJob> jobOpt = judgeJobRepository.findNextQueuedJobForUpdate();
    if (jobOpt.isEmpty()) {
      return null;
    }

    JudgeJob job = jobOpt.get();
    Submission submission = job.getSubmission();
    Lab lab = submission.getLab();
    User student = submission.getStudent();
    String resolvedTraceId =
        (job.getTraceParent() != null && !job.getTraceParent().isBlank())
            ? RequestLoggingMdcFilter.extractOrGenerateTraceId(job.getTraceParent())
            : (submission.getTraceId() != null && !submission.getTraceId().isBlank()
                ? submission.getTraceId()
                : RequestLoggingMdcFilter.extractOrGenerateTraceId(null));

    MDC.put(RequestLoggingMdcFilter.MDC_SUBMISSION_ID, String.valueOf(submission.getId()));
    MDC.put(RequestLoggingMdcFilter.MDC_LAB_ID, String.valueOf(lab.getId()));
    MDC.put(RequestLoggingMdcFilter.MDC_JOB_ID, String.valueOf(job.getId()));
    MDC.put(RequestLoggingMdcFilter.MDC_TRACE_ID, resolvedTraceId);
    try {
      log.info(
          "Processing judge job id={}, submissionId={}, labId={}",
          job.getId(),
          submission.getId(),
          lab.getId());
    } finally {
      MDC.remove(RequestLoggingMdcFilter.MDC_SUBMISSION_ID);
      MDC.remove(RequestLoggingMdcFilter.MDC_LAB_ID);
      MDC.remove(RequestLoggingMdcFilter.MDC_JOB_ID);
      MDC.remove(RequestLoggingMdcFilter.MDC_TRACE_ID);
    }

    OffsetDateTime claimedAt = OffsetDateTime.now();
    job.setStatus("running");
    job.setLockedAt(claimedAt);
    job.setLockedBy("worker-" + Thread.currentThread().getName());
    submission.setJudgeStatus("running");
    judgeJobRepository.save(job);
    submissionRepository.save(submission);

    List<LabTest> labTests = labTestRepository.findByLabIdOrderByOrderIndexAsc(lab.getId());
    List<TestCaseSpec> testSpecs =
        labTests.stream()
            .map(
                t ->
                    new TestCaseSpec(
                        t.getName(),
                        t.getInputData(),
                        t.getExpectedOutput(),
                        t.getTimeLimitMs(),
                        t.getMemoryLimitMb()))
            .toList();

    JudgeStatusSseEvent runningEvent =
        new JudgeStatusSseEvent(
            submission.getId(),
            lab.getId(),
            "running",
            submission.getPassedTests(),
            testSpecs.size(),
            null,
            null,
            null,
            submission.getScoreTenths(),
            null);

    Instant enqueuedAt =
        job.getCreatedAt() != null
            ? job.getCreatedAt().toInstant()
            : (submission.getSubmittedAt() != null
                ? submission.getSubmittedAt().toInstant()
                : claimedAt.toInstant());

    return new ClaimedJob(
        job.getId(),
        submission.getId(),
        lab.getId(),
        resolvedTraceId,
        job.getTraceParent(),
        enqueuedAt,
        claimedAt.toInstant(),
        lab.getStatementMd(),
        lab.getCostCapUsd(),
        student.getId(),
        student.getEmail(),
        student.getFullName(),
        submission.getSourceCode(),
        testSpecs,
        runningEvent);
  }

  /** Transaction 2: Lưu kết quả chấm + phán quyết nguyên tử và trả về sự kiện SSE cuối. */
  private JudgeStatusSseEvent completeJob(
      ClaimedJob claimed, SandboxRunResult sandboxResult, CheckPipelineResult pipelineResult) {
    JudgeJob job = judgeJobRepository.findById(claimed.jobId()).orElseThrow();
    Submission submission = submissionRepository.findById(claimed.submissionId()).orElseThrow();

    int passedTests = sandboxResult.passedTests();
    int totalTests = sandboxResult.totalTests();
    String judgeStatus = sandboxResult.judgeStatus();
    Integer execTime = sandboxResult.executionTimeMs();
    Integer memoryKb = sandboxResult.memoryKb();
    String compileError = sandboxResult.compileError();

    submission.setPassedTests(passedTests);
    submission.setTotalTests(totalTests);
    submission.setExecutionTimeMs(execTime);
    submission.setMemoryKb(memoryKb);
    submission.setCompileError(compileError);

    // Điểm chức năng thuần từ bộ test (thang 0..100 tenths).
    // Tuyệt đối không tự trừ điểm theo verdict của checker ở bước này (Syllabus Rule):
    // điểm trừ chỉ được tính khi TA xác nhận quyết định trong Review Queue.
    int functionalScoreTenths = totalTests > 0 ? (passedTests * 100) / totalTests : 0;

    // Đồng bộ CountedSubmission trước để thỏa mãn khóa ngoại review_items -> counted_submissions
    syncCountedSubmission(
        submission.getId(),
        claimed.labId(),
        claimed.studentId().toString(),
        judgeStatus,
        functionalScoreTenths);

    if (pipelineResult != null) {
      persistConstraintResults(submission, pipelineResult);
    }

    OffsetDateTime now = OffsetDateTime.now();
    LeetKobTracer tracer = leetKobTracer != null ? leetKobTracer : LeetKobTracer.noop();
    Span saveVerdictSpan =
        tracer
            .spanBuilder("save_verdict")
            .setSpanKind(SpanKind.INTERNAL)
            .setAttribute("submission.id", (long) submission.getId())
            .setAttribute("lab.id", (long) claimed.labId())
            .setAttribute("submission.judge_status", judgeStatus != null ? judgeStatus : "UNKNOWN")
            .setAttribute("submission.score_tenths", (long) functionalScoreTenths)
            .startSpan();
    try (Scope ignored = saveVerdictSpan.makeCurrent()) {
      submission.setJudgeStatus(judgeStatus);
      submission.setScoreTenths(functionalScoreTenths);
      submission.setJudgedAt(now);
      submissionRepository.save(submission);

      job.setStatus("done");
      job.setFinishedAt(now);
      judgeJobRepository.save(job);
    } catch (RuntimeException ex) {
      saveVerdictSpan.recordException(ex);
      saveVerdictSpan.setStatus(StatusCode.ERROR, ex.getMessage());
      throw ex;
    } finally {
      saveVerdictSpan.end();
    }

    if (leetKobMetrics != null) {
      OffsetDateTime startedAt =
          submission.getSubmittedAt() != null ? submission.getSubmittedAt() : job.getCreatedAt();
      if (startedAt != null) {
        Duration elapsed = Duration.between(startedAt, now);
        if (!elapsed.isNegative()) {
          leetKobMetrics.recordJudgeDuration(judgeStatus, elapsed);
        }
      }
    }

    log.info(
        "Finished judge job id={}, submissionId={}, finalStatus={}, score={}",
        job.getId(),
        submission.getId(),
        judgeStatus,
        functionalScoreTenths);

    return new JudgeStatusSseEvent(
        submission.getId(),
        claimed.labId(),
        judgeStatus,
        passedTests,
        totalTests,
        execTime,
        memoryKb,
        compileError,
        functionalScoreTenths,
        now);
  }

  private CheckPipelineResult evaluateConstraintsOutsideTx(ClaimedJob claimed) {
    List<LabConstraint> constraints = labConstraintRepository.findByLabId(claimed.labId());

    List<String> piiTokens = new ArrayList<>();
    if (claimed.studentEmail() != null) {
      piiTokens.add(claimed.studentEmail());
    }
    if (claimed.studentFullName() != null) {
      piiTokens.add(claimed.studentFullName());
    }

    List<ConstraintSpec> constraintSpecs =
        constraints.stream()
            .map(
                constraint ->
                    ConstraintSpec.builder()
                        .constraintId(constraint.getId().getConstraintId())
                        .type(constraint.getConstraintType())
                        .description(constraint.getDescription())
                        .deductionTenths(constraint.getDeductionTenths())
                        .build())
            .toList();

    BigDecimal remainingBudgetUsd = calculateRemainingBudgetUsd(claimed);
    CheckRequest checkRequest =
        CheckRequest.builder()
            .solutionKey("submission-" + claimed.submissionId())
            .statementMd(claimed.labStatementMd())
            .sourceCode(claimed.sourceCode())
            .piiTokensToStrip(piiTokens)
            .constraints(constraintSpecs)
            .remainingBudgetUsd(remainingBudgetUsd)
            .modelOff(isModelOffEnabled())
            .build();

    return constraintCheckPipeline.check(checkRequest);
  }

  private void persistConstraintResults(Submission submission, CheckPipelineResult pipelineResult) {
    submission.setStrippedCode(pipelineResult.strippedCode());

    persistLlmCallLogs(submission, pipelineResult.callLogs());

    if (pipelineResult.verdicts() != null) {
      for (ConstraintVerdictResult verdict : pipelineResult.verdicts()) {
        String evidenceJson = serializeEvidence(verdict);
        ReviewQueueSampler.SamplingOutcome sampling =
            reviewQueueSampler.evaluate(verdict.verdict());

        ReviewItem reviewItem =
            ReviewItem.builder()
                .id(
                    ReviewItemId.builder()
                        .submissionId(submission.getId())
                        .constraintId(verdict.constraintId())
                        .build())
                .decision(null)
                .verdict(verdict.verdict())
                .source(verdict.source())
                .evidenceJson(evidenceJson)
                .guardrailReason(verdict.guardrailReason())
                .inQueue(sampling.inQueue())
                .sampledPass(sampling.sampledPass())
                .build();
        reviewItemRepository.save(reviewItem);
        if (leetKobMetrics != null) {
          leetKobMetrics.recordVerdict(verdict.verdict());
        }
      }
    }
  }

  private boolean isModelOffEnabled() {
    if (modelOffRaw == null) {
      return false;
    }
    String normalized = modelOffRaw.trim();
    return "1".equals(normalized) || "true".equalsIgnoreCase(normalized);
  }

  private BigDecimal calculateRemainingBudgetUsd(ClaimedJob claimed) {
    BigDecimal costCap =
        claimed.labCostCapUsd() != null ? claimed.labCostCapUsd() : BigDecimal.ZERO;
    BigDecimal spent = llmCallLogRepository.sumCostUsdByLabId(claimed.labId());
    BigDecimal safeSpent = spent != null ? spent : BigDecimal.ZERO;
    return costCap.subtract(safeSpent).max(BigDecimal.ZERO);
  }

  private void persistLlmCallLogs(Submission submission, List<LlmCallRecord> callLogs) {
    if (callLogs == null || callLogs.isEmpty()) {
      return;
    }
    Lab lab = submission.getLab();
    for (LlmCallRecord callRecord : callLogs) {
      LlmCallLog logEntity =
          LlmCallLog.builder()
              .submission(submission)
              .lab(lab)
              .constraintId(callRecord.constraintId())
              .provider(callRecord.provider())
              .model(callRecord.model())
              .providerRequestId(callRecord.providerRequestId())
              .promptTokens(callRecord.promptTokens())
              .completionTokens(callRecord.completionTokens())
              .latencyMs(callRecord.latencyMs())
              .costUsd(callRecord.costUsd() != null ? callRecord.costUsd() : BigDecimal.ZERO)
              .sanitizedPrompt(callRecord.sanitizedPrompt())
              .rawResponse(callRecord.rawResponse())
              .verdict(callRecord.verdict())
              .guardrailReason(callRecord.guardrailReason())
              .build();
      llmCallLogRepository.save(logEntity);
      if (leetKobMetrics != null) {
        leetKobMetrics.recordLlmCall(callRecord);
      }
    }
  }

  private String serializeEvidence(ConstraintVerdictResult verdict) {
    if (verdict.evidence() == null) {
      return "[]";
    }
    try {
      return objectMapper.writeValueAsString(verdict.evidence());
    } catch (JsonProcessingException ignore) {
      return "[]";
    }
  }

  /**
   * Đồng bộ bản ghi sang bảng counted_submissions để bảo toàn khóa ngoại của review_items và tính
   * tương thích ngược với hợp đồng PA#2. Nếu sinh viên nộp lại bài mới trên cùng 1 lab, thay thế
   * bản ghi cũ theo ràng buộc UNIQUE (lab_id, student_id).
   */
  private void syncCountedSubmission(
      Integer submissionId, Integer labId, String studentId, String judgeStatus, int scoreTenths) {
    Optional<CountedSubmission> existingForStudent =
        countedSubmissionRepository.findByLabIdAndStudentId(labId, studentId);
    if (existingForStudent.isPresent() && !existingForStudent.get().getId().equals(submissionId)) {
      int oldId = existingForStudent.get().getId();
      reviewItemRepository.deleteBySubmissionId(oldId);
      countedSubmissionRepository.deleteById(oldId);
      countedSubmissionRepository.flush();
    }

    CountedSubmission counted =
        countedSubmissionRepository
            .findById(submissionId)
            .orElseGet(
                () ->
                    CountedSubmission.builder()
                        .id(submissionId)
                        .labId(labId)
                        .studentId(studentId)
                        .build());

    counted.setJudgeStatus(judgeStatus);
    counted.setScoreTenths(scoreTenths);
    countedSubmissionRepository.save(counted);
  }
}

package com.leetkob.service.impl;

import com.leetkob.domain.EvidenceJson;
import com.leetkob.dto.submission.JudgeStatusSseEvent;
import com.leetkob.dto.submission.PublishedDeductionItem;
import com.leetkob.dto.submission.SubmissionDetail;
import com.leetkob.dto.submission.SubmissionSummary;
import com.leetkob.entity.JudgeJob;
import com.leetkob.entity.Lab;
import com.leetkob.entity.LabConstraint;
import com.leetkob.entity.PublishedMark;
import com.leetkob.entity.ReviewItem;
import com.leetkob.entity.Submission;
import com.leetkob.entity.User;
import com.leetkob.entity.id.PublishedMarkId;
import com.leetkob.entity.id.ReviewItemId;
import com.leetkob.exception.problem.ProblemException;
import com.leetkob.exception.problem.ProblemKind;
import com.leetkob.observability.logging.RequestLoggingMdcFilter;
import com.leetkob.observability.tracing.LeetKobTracer;
import com.leetkob.repository.JudgeJobRepository;
import com.leetkob.repository.LabConstraintRepository;
import com.leetkob.repository.LabRepository;
import com.leetkob.repository.PublicationRepository;
import com.leetkob.repository.PublishedMarkRepository;
import com.leetkob.repository.ReviewItemRepository;
import com.leetkob.repository.SubmissionRepository;
import com.leetkob.repository.UserRepository;
import com.leetkob.service.SubmissionService;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cài đặt nghiệp vụ nộp bài, kiểm tra deadline, xử lý Idempotency và truy vấn kết quả bài nộp. */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmissionServiceImpl implements SubmissionService {

  private final SubmissionRepository submissionRepository;
  private final JudgeJobRepository judgeJobRepository;
  private final LabRepository labRepository;
  private final UserRepository userRepository;
  private final PublicationRepository publicationRepository;
  private final PublishedMarkRepository publishedMarkRepository;
  private final LabConstraintRepository labConstraintRepository;
  private final ReviewItemRepository reviewItemRepository;

  @Autowired(required = false)
  private LeetKobTracer leetKobTracer;

  @Override
  @Transactional
  public SubmissionSummary submit(
      int labId, UUID studentId, String sourceCode, String idempotencyKey, String traceParent) {
    LeetKobTracer tracer = leetKobTracer != null ? leetKobTracer : LeetKobTracer.noop();
    Context parentContext = tracer.extractParentContext(traceParent);
    Span httpSubmitSpan =
        tracer
            .spanBuilder("http_submit")
            .setParent(parentContext)
            .setSpanKind(SpanKind.SERVER)
            .setAttribute("lab.id", (long) labId)
            .setAttribute("http.route", "/v1/labs/{labId}/submissions")
            .startSpan();

    try (Scope ignored = httpSubmitSpan.makeCurrent()) {
      return doSubmit(labId, studentId, sourceCode, idempotencyKey, traceParent, httpSubmitSpan);
    } catch (RuntimeException ex) {
      httpSubmitSpan.recordException(ex);
      httpSubmitSpan.setStatus(StatusCode.ERROR, ex.getMessage());
      throw ex;
    } finally {
      httpSubmitSpan.end();
    }
  }

  private SubmissionSummary doSubmit(
      int labId,
      UUID studentId,
      String sourceCode,
      String idempotencyKey,
      String traceParent,
      Span httpSubmitSpan) {

    Lab lab =
        labRepository
            .findById(labId)
            .orElseThrow(() -> new ProblemException(ProblemKind.NOT_FOUND));

    // Kiểm tra hạn nộp bài: nếu đã qua deadline, fail-closed với 409 DEADLINE_PASSED
    if (lab.getDeadline() != null && !lab.getDeadline().isBlank()) {
      try {
        Instant deadline = Instant.parse(lab.getDeadline());
        if (Instant.now().isAfter(deadline)) {
          throw new ProblemException(ProblemKind.DEADLINE_PASSED);
        }
      } catch (DateTimeParseException ignored) {
      }
    }

    User student =
        userRepository
            .findById(studentId)
            .orElseThrow(() -> new ProblemException(ProblemKind.NOT_FOUND));

    // Xử lý Idempotency-Key
    if (idempotencyKey != null && !idempotencyKey.isBlank()) {
      Optional<Submission> existing =
          submissionRepository.findByLabIdAndStudentIdAndIdempotencyKey(
              labId, studentId, idempotencyKey);
      if (existing.isPresent()) {
        String previousSubmissionId = MDC.get(RequestLoggingMdcFilter.MDC_SUBMISSION_ID);
        MDC.put(RequestLoggingMdcFilter.MDC_SUBMISSION_ID, String.valueOf(existing.get().getId()));
        try {
          log.info(
              "Idempotency hit for labId={}, key={}. Returning existing submission id={}",
              labId,
              idempotencyKey,
              existing.get().getId());
        } finally {
          if (previousSubmissionId != null) {
            MDC.put(RequestLoggingMdcFilter.MDC_SUBMISSION_ID, previousSubmissionId);
          } else {
            MDC.remove(RequestLoggingMdcFilter.MDC_SUBMISSION_ID);
          }
        }
        return toSummary(existing.get(), isLabPublished(labId));
      }
    }

    // Dùng traceId từ OpenTelemetry http_submit span (hoặc W3C traceparent/MDC) để nối xuyên API ->
    // Worker
    LeetKobTracer tracer = leetKobTracer != null ? leetKobTracer : LeetKobTracer.noop();
    String propagatedTraceParent = tracer.injectTraceparent(httpSubmitSpan);
    if (propagatedTraceParent == null || propagatedTraceParent.isBlank()) {
      propagatedTraceParent = traceParent;
    }

    String existingMdcTraceId = MDC.get(RequestLoggingMdcFilter.MDC_TRACE_ID);
    String traceId =
        httpSubmitSpan.getSpanContext().isValid()
            ? httpSubmitSpan.getSpanContext().getTraceId()
            : ((traceParent != null && !traceParent.isBlank())
                ? RequestLoggingMdcFilter.extractOrGenerateTraceId(traceParent)
                : (existingMdcTraceId != null && !existingMdcTraceId.isBlank()
                    ? existingMdcTraceId
                    : RequestLoggingMdcFilter.extractOrGenerateTraceId(null)));

    Submission submission =
        Submission.builder()
            .lab(lab)
            .student(student)
            .sourceCode(sourceCode)
            .judgeStatus("queued")
            .scoreTenths(0)
            .passedTests(0)
            .totalTests(0)
            .traceId(traceId)
            .idempotencyKey(
                (idempotencyKey != null && !idempotencyKey.isBlank()) ? idempotencyKey : null)
            .build();

    submission = submissionRepository.save(submission);
    httpSubmitSpan.setAttribute("submission.id", (long) submission.getId());

    // Enqueue vào bảng judge_jobs kèm W3C traceparent để Worker nối tiếp cùng 1 trace
    JudgeJob job =
        JudgeJob.builder()
            .submission(submission)
            .status("queued")
            .traceParent(propagatedTraceParent)
            .build();

    judgeJobRepository.save(job);

    String previousSubmissionId = MDC.get(RequestLoggingMdcFilter.MDC_SUBMISSION_ID);
    String previousTraceId = MDC.get(RequestLoggingMdcFilter.MDC_TRACE_ID);
    String previousSpanId = MDC.get("spanId");
    MDC.put(RequestLoggingMdcFilter.MDC_SUBMISSION_ID, String.valueOf(submission.getId()));
    MDC.put(RequestLoggingMdcFilter.MDC_TRACE_ID, traceId);
    if (httpSubmitSpan.getSpanContext().isValid()) {
      MDC.put("spanId", httpSubmitSpan.getSpanContext().getSpanId());
    }
    try {
      log.info(
          "Enqueued new submission id={} for labId={}, traceId={}",
          submission.getId(),
          labId,
          traceId);
    } finally {
      if (previousSubmissionId != null) {
        MDC.put(RequestLoggingMdcFilter.MDC_SUBMISSION_ID, previousSubmissionId);
      } else {
        MDC.remove(RequestLoggingMdcFilter.MDC_SUBMISSION_ID);
      }
      if (previousTraceId != null) {
        MDC.put(RequestLoggingMdcFilter.MDC_TRACE_ID, previousTraceId);
      } else {
        MDC.remove(RequestLoggingMdcFilter.MDC_TRACE_ID);
      }
      if (previousSpanId != null) {
        MDC.put("spanId", previousSpanId);
      } else {
        MDC.remove("spanId");
      }
    }

    return toSummary(submission, false);
  }

  @Override
  @Transactional(readOnly = true)
  public List<SubmissionSummary> getLabSubmissions(int labId, UUID currentUserId, String role) {
    boolean published = isLabPublished(labId);

    List<Submission> submissions;
    if ("student".equalsIgnoreCase(role)) {
      // Sinh viên chỉ thấy các bài nộp của chính mình
      submissions =
          submissionRepository.findByLabIdAndStudentIdOrderBySubmittedAtDesc(labId, currentUserId);
    } else {
      // TA/Admin thấy toàn bộ bài nộp của lab
      submissions = submissionRepository.findByLabIdOrderBySubmittedAtDesc(labId);
    }

    return submissions.stream().map(s -> toSummary(s, published)).toList();
  }

  @Override
  @Transactional(readOnly = true)
  public SubmissionDetail getSubmissionDetail(int submissionId, UUID currentUserId, String role) {

    Submission sub =
        submissionRepository
            .findById(submissionId)
            .orElseThrow(() -> new ProblemException(ProblemKind.NOT_FOUND));

    // Sinh viên chỉ được xem bài nộp của chính mình
    if ("student".equalsIgnoreCase(role) && !sub.getStudent().getId().equals(currentUserId)) {
      throw new ProblemException(ProblemKind.NOT_FOUND);
    }

    boolean published = isLabPublished(sub.getLab().getId());

    List<PublishedDeductionItem> deductions = null;
    if (published) {
      // Khi đã Publish: nạp danh sách khấu trừ điểm vi phạm đã được TA xác nhận
      List<LabConstraint> constraints = labConstraintRepository.findByLabId(sub.getLab().getId());
      deductions = new ArrayList<>();
      for (LabConstraint c : constraints) {
        // Tìm review item tương ứng
        Optional<ReviewItem> rOpt =
            reviewItemRepository.findById(
                ReviewItemId.builder()
                    .submissionId(sub.getId())
                    .constraintId(c.getId().getConstraintId())
                    .build());
        if (rOpt.isPresent()) {
          ReviewItem r = rOpt.get();
          if ("violation".equalsIgnoreCase(r.getDecision())) {
            deductions.add(
                PublishedDeductionItem.builder()
                    .constraintId(c.getId().getConstraintId())
                    .verdict(r.getDecision())
                    .deductionTenths(c.getDeductionTenths())
                    .description(c.getDescription())
                    .evidence(EvidenceJson.confirmedEvidence(r))
                    .reason(deductionReason(r))
                    .build());
          }
        }
      }
    }

    Integer publishedScore =
        published
            ? resolvePublishedScore(sub.getLab().getId(), sub.getId(), sub.getScoreTenths())
            : null;

    return SubmissionDetail.builder()
        .id(sub.getId())
        .labId(sub.getLab().getId())
        .studentId(sub.getStudent().getId())
        .studentName(
            sub.getStudent().getFullName() != null
                ? sub.getStudent().getFullName()
                : sub.getStudent().getEmail())
        .judgeStatus(sub.getJudgeStatus())
        .scoreTenths(sub.getScoreTenths())
        .publishedScoreTenths(publishedScore)
        .isCounted(true)
        .passedTests(sub.getPassedTests())
        .totalTests(sub.getTotalTests())
        .executionTimeMs(sub.getExecutionTimeMs())
        .memoryKb(sub.getMemoryKb())
        .compileError(sub.getCompileError())
        .submittedAt(sub.getSubmittedAt())
        .judgedAt(sub.getJudgedAt())
        .traceId(sub.getTraceId())
        .sourceCode(sub.getSourceCode())
        .strippedCode(sub.getStrippedCode())
        .publishedDeductions(deductions)
        .build();
  }

  /**
   * The TA's own note when there is one; never reveals an overturned or unsure verdict (FAQ-08).
   */
  private static String deductionReason(ReviewItem item) {
    if (item.getDecisionNote() != null && !item.getDecisionNote().isBlank()) {
      return item.getDecisionNote();
    }
    if ("hard_rule".equals(item.getSource()) && "violation".equals(item.getVerdict())) {
      return "The cited code uses a construct this constraint forbids. Confirmed by the TA.";
    }
    return "The TA reviewed the cited code and confirmed that it violates this constraint.";
  }

  @Override
  @Transactional(readOnly = true)
  public JudgeStatusSseEvent getSubmissionSseSnapshot(
      int submissionId, UUID currentUserId, String role) {
    Submission sub =
        submissionRepository
            .findById(submissionId)
            .orElseThrow(() -> new ProblemException(ProblemKind.NOT_FOUND));

    // Sinh viên chỉ được theo dõi bài nộp của chính mình (trả 404 nếu xem bài người khác)
    if ("student".equalsIgnoreCase(role) && !sub.getStudent().getId().equals(currentUserId)) {
      throw new ProblemException(ProblemKind.NOT_FOUND);
    }

    return new JudgeStatusSseEvent(
        sub.getId(),
        sub.getLab().getId(),
        sub.getJudgeStatus(),
        sub.getPassedTests(),
        sub.getTotalTests(),
        sub.getExecutionTimeMs(),
        sub.getMemoryKb(),
        sub.getCompileError(),
        sub.getScoreTenths(),
        sub.getJudgedAt());
  }

  private boolean isLabPublished(int labId) {
    return publicationRepository.existsById(labId);
  }

  private Integer resolvePublishedScore(int labId, int submissionId, Integer fallbackScore) {
    return publishedMarkRepository
        .findById(PublishedMarkId.builder().labId(labId).submissionId(submissionId).build())
        .map(PublishedMark::getScoreTenths)
        .orElse(fallbackScore);
  }

  private SubmissionSummary toSummary(Submission s, boolean isPublished) {
    Integer publishedScore =
        isPublished
            ? resolvePublishedScore(s.getLab().getId(), s.getId(), s.getScoreTenths())
            : null;
    return SubmissionSummary.builder()
        .id(s.getId())
        .labId(s.getLab().getId())
        .studentId(s.getStudent().getId())
        .studentName(
            s.getStudent().getFullName() != null
                ? s.getStudent().getFullName()
                : s.getStudent().getEmail())
        .judgeStatus(s.getJudgeStatus())
        .scoreTenths(s.getScoreTenths())
        .publishedScoreTenths(publishedScore)
        .isCounted(true)
        .passedTests(s.getPassedTests())
        .totalTests(s.getTotalTests())
        .executionTimeMs(s.getExecutionTimeMs())
        .memoryKb(s.getMemoryKb())
        .compileError(s.getCompileError())
        .submittedAt(s.getSubmittedAt())
        .judgedAt(s.getJudgedAt())
        .traceId(s.getTraceId())
        .build();
  }
}

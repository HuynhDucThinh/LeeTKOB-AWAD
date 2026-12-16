package com.leetkob.observability.tracing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leetkob.checker.DefaultConstraintCheckPipeline;
import com.leetkob.checker.llm.LlmClient;
import com.leetkob.checker.llm.LlmRawResponse;
import com.leetkob.domain.ReviewQueueSampler;
import com.leetkob.entity.JudgeJob;
import com.leetkob.entity.Lab;
import com.leetkob.entity.LabConstraint;
import com.leetkob.entity.LabTest;
import com.leetkob.entity.Submission;
import com.leetkob.entity.User;
import com.leetkob.entity.id.LabConstraintId;
import com.leetkob.repository.CountedSubmissionRepository;
import com.leetkob.repository.JudgeJobRepository;
import com.leetkob.repository.LabConstraintRepository;
import com.leetkob.repository.LabRepository;
import com.leetkob.repository.LabTestRepository;
import com.leetkob.repository.LlmCallLogRepository;
import com.leetkob.repository.PublicationRepository;
import com.leetkob.repository.PublishedMarkRepository;
import com.leetkob.repository.ReviewItemRepository;
import com.leetkob.repository.SubmissionRepository;
import com.leetkob.repository.UserRepository;
import com.leetkob.sandbox.SandboxRunResult;
import com.leetkob.sandbox.SandboxRunner;
import com.leetkob.service.SubmissionEventBroadcaster;
import com.leetkob.service.impl.SubmissionServiceImpl;
import com.leetkob.worker.JudgeWorker;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class TracingPropagationUnitTest {

  @Test
  void propagatesW3cTraceparentAcrossJudgeJobsQueueWithAllRequiredSpansAndLlmAttributes() {
    InMemorySpanExporter spanExporter = InMemorySpanExporter.create();
    SdkTracerProvider tracerProvider =
        SdkTracerProvider.builder()
            .addSpanProcessor(SimpleSpanProcessor.create(spanExporter))
            .build();
    OpenTelemetrySdk openTelemetry =
        OpenTelemetrySdk.builder()
            .setTracerProvider(tracerProvider)
            .setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
            .build();
    LeetKobTracer tracer = new LeetKobTracer(openTelemetry);

    try {
      SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
      JudgeJobRepository judgeJobRepository = mock(JudgeJobRepository.class);
      LabRepository labRepository = mock(LabRepository.class);
      UserRepository userRepository = mock(UserRepository.class);
      PublicationRepository publicationRepository = mock(PublicationRepository.class);
      PublishedMarkRepository publishedMarkRepository = mock(PublishedMarkRepository.class);
      LabConstraintRepository labConstraintRepository = mock(LabConstraintRepository.class);
      ReviewItemRepository reviewItemRepository = mock(ReviewItemRepository.class);
      LabTestRepository labTestRepository = mock(LabTestRepository.class);
      CountedSubmissionRepository countedSubmissionRepository =
          mock(CountedSubmissionRepository.class);
      LlmCallLogRepository llmCallLogRepository = mock(LlmCallLogRepository.class);
      SandboxRunner sandboxRunner = mock(SandboxRunner.class);
      SubmissionEventBroadcaster broadcaster = mock(SubmissionEventBroadcaster.class);
      TransactionTemplate txTemplate = mock(TransactionTemplate.class);

      when(txTemplate.execute(any()))
          .thenAnswer(
              inv -> {
                TransactionCallback<?> cb = inv.getArgument(0);
                return cb.doInTransaction(mock(TransactionStatus.class));
              });

      UUID studentId = UUID.randomUUID();
      User student =
          User.builder()
              .id(studentId)
              .email("23120197@student.hcmus.edu.vn")
              .fullName("Tra Van Sy")
              .role("student")
              .build();
      Lab lab =
          Lab.builder()
              .id(7)
              .classId(1)
              .deadline("2099-12-31T00:00:00Z")
              .statementMd("# Sort using Merge Sort")
              .costCapUsd(new BigDecimal("2.0000"))
              .build();

      String cppCode = "int main() {\n  int a = 1;\n  return 0;\n}";
      AtomicReference<Submission> savedSubmission = new AtomicReference<>();
      AtomicReference<JudgeJob> savedJob = new AtomicReference<>();

      when(labRepository.findById(7)).thenReturn(Optional.of(lab));
      when(userRepository.findById(studentId)).thenReturn(Optional.of(student));
      when(submissionRepository.save(any(Submission.class)))
          .thenAnswer(
              inv -> {
                Submission s = inv.getArgument(0);
                if (s.getId() == null) {
                  s.setId(42);
                  s.setSubmittedAt(OffsetDateTime.now().minusSeconds(2));
                }
                savedSubmission.set(s);
                return s;
              });
      when(judgeJobRepository.save(any(JudgeJob.class)))
          .thenAnswer(
              inv -> {
                JudgeJob j = inv.getArgument(0);
                if (j.getId() == null) {
                  j.setId(99L);
                  j.setCreatedAt(OffsetDateTime.now().minusSeconds(2));
                }
                savedJob.set(j);
                return j;
              });

      // Step 1: API receives submission and injects W3C traceparent into judge_jobs
      SubmissionServiceImpl submissionService =
          new SubmissionServiceImpl(
              submissionRepository,
              judgeJobRepository,
              labRepository,
              userRepository,
              publicationRepository,
              publishedMarkRepository,
              labConstraintRepository,
              reviewItemRepository);
      ReflectionTestUtils.setField(submissionService, "leetKobTracer", tracer);

      submissionService.submit(7, studentId, cppCode, "idem-trace-1", null);

      JudgeJob queuedJob = savedJob.get();
      assertThat(queuedJob).isNotNull();
      assertThat(queuedJob.getTraceParent()).matches("^00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$");

      // Step 2: Worker claims job from judge_jobs and runs sandbox + hard_rules + llm_call + save
      when(judgeJobRepository.findNextQueuedJobForUpdate()).thenReturn(Optional.of(queuedJob));
      when(judgeJobRepository.findById(99L)).thenReturn(Optional.of(queuedJob));
      when(submissionRepository.findById(42)).thenReturn(Optional.of(savedSubmission.get()));
      when(labTestRepository.findByLabIdOrderByOrderIndexAsc(7))
          .thenReturn(
              List.of(
                  LabTest.builder()
                      .id(1L)
                      .lab(lab)
                      .name("sample-1")
                      .inputData("1")
                      .expectedOutput("1")
                      .timeLimitMs(1000)
                      .memoryLimitMb(128)
                      .orderIndex(0)
                      .build()));
      when(sandboxRunner.compileAndRun(any(), any()))
          .thenReturn(new SandboxRunResult("AC", 1, 1, 15, 2048, null));
      when(labConstraintRepository.findByLabId(7))
          .thenReturn(
              List.of(
                  LabConstraint.builder()
                      .id(LabConstraintId.builder().labId(7).constraintId("C1").build())
                      .lab(lab)
                      .constraintType("hard")
                      .description("Do not use `std::sort`.")
                      .deductionTenths(20)
                      .build(),
                  LabConstraint.builder()
                      .id(LabConstraintId.builder().labId(7).constraintId("C2").build())
                      .lab(lab)
                      .constraintType("semantic")
                      .description("Implement merge sort in O(n log n).")
                      .deductionTenths(30)
                      .build()));
      when(llmCallLogRepository.sumCostUsdByLabId(7)).thenReturn(BigDecimal.ZERO);
      when(countedSubmissionRepository.findByLabIdAndStudentId(7, studentId.toString()))
          .thenReturn(Optional.empty());
      when(countedSubmissionRepository.findById(42)).thenReturn(Optional.empty());

      LlmClient fakeLlm =
          new LlmClient() {
            @Override
            public String providerName() {
              return "groq";
            }

            @Override
            public String modelName() {
              return "openai/gpt-oss-120b";
            }

            @Override
            public LlmRawResponse evaluateConstraint(
                com.leetkob.checker.llm.LlmPromptPayload payload) {
              return LlmRawResponse.builder()
                  .provider("groq")
                  .model("openai/gpt-oss-120b")
                  .providerRequestId("req_trace_test_001")
                  .promptTokens(950)
                  .completionTokens(120)
                  .latencyMs(310)
                  .costUsd(new BigDecimal("0.000215"))
                  .rawContent(
                      "{\"verdicts\":[{\"constraint_id\":\"C2\",\"verdict\":\"pass\",\"evidence\":[]}]}")
                  .build();
            }
          };

      DefaultConstraintCheckPipeline pipeline =
          DefaultConstraintCheckPipeline.builder().llmClient(fakeLlm).tracer(tracer).build();

      JudgeWorker worker =
          new JudgeWorker(
              judgeJobRepository,
              submissionRepository,
              labTestRepository,
              labConstraintRepository,
              countedSubmissionRepository,
              reviewItemRepository,
              llmCallLogRepository,
              new ReviewQueueSampler(42L),
              sandboxRunner,
              pipeline,
              broadcaster,
              new ObjectMapper(),
              txTemplate);
      ReflectionTestUtils.setField(worker, "leetKobTracer", tracer);
      ReflectionTestUtils.setField(worker, "modelOffRaw", "false");

      assertThat(worker.processNextJob()).isTrue();

      // Verify all 7 spans share 1 traceId and form a connected trace across the queue
      List<SpanData> spans = spanExporter.getFinishedSpanItems();
      Map<String, SpanData> byName =
          spans.stream()
              .collect(Collectors.toMap(SpanData::getName, Function.identity(), (a, b) -> a));

      assertThat(byName.keySet())
          .contains(
              "http_submit",
              "queue_wait",
              "worker_claim",
              "sandbox_execute",
              "hard_rules",
              "llm_call",
              "save_verdict");

      String rootTraceId = byName.get("http_submit").getTraceId();
      String httpSubmitSpanId = byName.get("http_submit").getSpanId();
      String workerClaimSpanId = byName.get("worker_claim").getSpanId();

      for (SpanData span : spans) {
        assertThat(span.getTraceId()).isEqualTo(rootTraceId);
      }

      assertThat(byName.get("queue_wait").getParentSpanId()).isEqualTo(httpSubmitSpanId);
      assertThat(byName.get("worker_claim").getParentSpanId()).isEqualTo(httpSubmitSpanId);
      assertThat(byName.get("sandbox_execute").getParentSpanId()).isEqualTo(workerClaimSpanId);
      assertThat(byName.get("hard_rules").getParentSpanId()).isEqualTo(workerClaimSpanId);
      assertThat(byName.get("llm_call").getParentSpanId()).isEqualTo(workerClaimSpanId);
      assertThat(byName.get("save_verdict").getParentSpanId()).isEqualTo(workerClaimSpanId);

      // Verify LLM span carries model, tokens, and cost without PII
      SpanData llmSpan = byName.get("llm_call");
      assertThat(llmSpan.getAttributes().get(AttributeKey.stringKey("llm.model")))
          .isEqualTo("openai/gpt-oss-120b");
      assertThat(llmSpan.getAttributes().get(AttributeKey.longKey("llm.tokens.prompt")))
          .isEqualTo(950L);
      assertThat(llmSpan.getAttributes().get(AttributeKey.longKey("llm.tokens.completion")))
          .isEqualTo(120L);
      assertThat(llmSpan.getAttributes().get(AttributeKey.doubleKey("llm.cost_usd")))
          .isEqualTo(0.000215);
      assertThat(llmSpan.getAttributes().asMap().toString())
          .doesNotContain("Tra Van Sy")
          .doesNotContain("23120197");
    } finally {
      tracerProvider.close();
    }
  }
}

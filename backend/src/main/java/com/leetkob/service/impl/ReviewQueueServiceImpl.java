package com.leetkob.service.impl;

import com.leetkob.checker.EvidenceLine;
import com.leetkob.domain.EvidenceJson;
import com.leetkob.domain.ReviewQueueSampler;
import com.leetkob.dto.publish.FieldErrorItem;
import com.leetkob.dto.review.ReviewItemResponse;
import com.leetkob.dto.review.ReviewQueuePageResponse;
import com.leetkob.dto.review.SubmitTaDecisionRequest;
import com.leetkob.entity.CountedSubmission;
import com.leetkob.entity.Lab;
import com.leetkob.entity.LabConstraint;
import com.leetkob.entity.ReviewItem;
import com.leetkob.entity.Submission;
import com.leetkob.entity.id.LabConstraintId;
import com.leetkob.entity.id.ReviewItemId;
import com.leetkob.exception.problem.ProblemException;
import com.leetkob.exception.problem.ProblemKind;
import com.leetkob.repository.CountedSubmissionRepository;
import com.leetkob.repository.LabConstraintRepository;
import com.leetkob.repository.LabRepository;
import com.leetkob.repository.PublicationRepository;
import com.leetkob.repository.ReviewItemRepository;
import com.leetkob.repository.SubmissionRepository;
import com.leetkob.repository.TaClassRepository;
import com.leetkob.security.CustomUserDetails;
import com.leetkob.service.ReviewQueueService;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReviewQueueServiceImpl implements ReviewQueueService {

  private static final Set<String> VALID_DECISIONS = Set.of("pass", "violation");
  private static final int MAX_NOTE_LENGTH = 2000;

  private final LabRepository labRepository;
  private final TaClassRepository taClassRepository;
  private final ReviewItemRepository reviewItemRepository;
  private final CountedSubmissionRepository countedSubmissionRepository;
  private final SubmissionRepository submissionRepository;
  private final LabConstraintRepository labConstraintRepository;
  private final PublicationRepository publicationRepository;
  private final ReviewQueueSampler reviewQueueSampler;

  @Override
  @Transactional
  public ReviewQueuePageResponse getReviewQueue(
      int labId, int page, int size, CustomUserDetails taUser) {
    requireOwnedLab(labId, taUser);

    if (page < 0) {
      throw new ProblemException(
          ProblemKind.VALIDATION, List.of(FieldErrorItem.forParameter("page", "must be >= 0")));
    }
    if (size <= 0 || size > 200) {
      throw new ProblemException(
          ProblemKind.VALIDATION,
          List.of(FieldErrorItem.forParameter("size", "must be between 1 and 200")));
    }

    ensurePassSamplingForLab(labId);

    List<ReviewItem> allItems = reviewItemRepository.findInQueueByLabId(labId);
    long total = allItems.size();
    int fromIndex = Math.min(page * size, allItems.size());
    int toIndex = Math.min(fromIndex + size, allItems.size());
    List<ReviewItem> pageSlice = allItems.subList(fromIndex, toIndex);

    Map<String, LabConstraint> constraintsById = loadConstraintsById(labId);
    List<ReviewItemResponse> responses =
        pageSlice.stream().map(item -> toResponse(labId, item, constraintsById)).toList();
    return new ReviewQueuePageResponse(responses, total, page, size);
  }

  @Override
  @Transactional
  public int ensurePassSamplingForLab(int labId) {
    List<ReviewItem> passItems = reviewItemRepository.findPassItemsByLabId(labId);
    if (passItems.isEmpty()) {
      return 0;
    }

    int alreadySampledCount = 0;
    List<ReviewItem> unsampledCandidates = new ArrayList<>();
    for (ReviewItem item : passItems) {
      if (Boolean.TRUE.equals(item.getInQueue()) || Boolean.TRUE.equals(item.getSampledPass())) {
        alreadySampledCount++;
      } else {
        unsampledCandidates.add(item);
      }
    }

    List<ReviewItem> newlySelected =
        reviewQueueSampler.selectAdditionalPassSamples(
            unsampledCandidates, alreadySampledCount, passItems.size());
    if (newlySelected.isEmpty()) {
      return 0;
    }

    for (ReviewItem selected : newlySelected) {
      selected.setInQueue(true);
      selected.setSampledPass(true);
    }
    reviewItemRepository.saveAllAndFlush(newlySelected);
    return newlySelected.size();
  }

  @Override
  @Transactional
  public ReviewItemResponse submitDecision(
      int labId,
      int submissionId,
      String constraintId,
      SubmitTaDecisionRequest request,
      CustomUserDetails taUser) {
    requireOwnedLab(labId, taUser);

    CountedSubmission counted =
        countedSubmissionRepository
            .findById(submissionId)
            .filter(s -> s.getLabId().equals(labId))
            .orElseThrow(() -> new ProblemException(ProblemKind.NOT_FOUND));

    ReviewItemId itemId =
        ReviewItemId.builder().submissionId(submissionId).constraintId(constraintId).build();
    ReviewItem item =
        reviewItemRepository
            .findById(itemId)
            .orElseThrow(() -> new ProblemException(ProblemKind.NOT_FOUND));

    if (request == null
        || request.decision() == null
        || !VALID_DECISIONS.contains(request.decision())) {
      throw new ProblemException(
          ProblemKind.VALIDATION,
          List.of(FieldErrorItem.forPointer("/decision", "must be pass or violation")));
    }

    // Same row lock as publish: a decision can never slip in while marks are being published.
    labRepository.findByIdForUpdate(labId);
    if (publicationRepository.existsById(labId)) {
      throw new ProblemException(ProblemKind.LAB_ALREADY_PUBLISHED);
    }

    applyDecisionEvidence(item, request);
    item.setDecision(request.decision());
    item.setDecidedBy(taUser.getEmail());
    item.setDecidedAt(OffsetDateTime.now(ZoneOffset.UTC));
    ReviewItem saved = reviewItemRepository.saveAndFlush(item);

    recalculateCountedScoreIfPrePublish(labId, counted);

    Map<String, LabConstraint> constraintsById = loadConstraintsById(labId);
    return toResponse(labId, saved, constraintsById);
  }

  /** A violation must point at code (FAQ-09): no evidence, no deduction. */
  private void applyDecisionEvidence(ReviewItem item, SubmitTaDecisionRequest request) {
    String note = request.note() == null ? "" : request.note().trim();
    if (note.length() > MAX_NOTE_LENGTH) {
      throw new ProblemException(
          ProblemKind.VALIDATION,
          List.of(
              FieldErrorItem.forPointer(
                  "/note", "must be at most " + MAX_NOTE_LENGTH + " characters")));
    }
    item.setDecisionNote(note.isEmpty() ? null : note);

    if (!"violation".equals(request.decision())) {
      item.setDecisionEvidenceJson(null);
      return;
    }

    List<Integer> requestedLines =
        request.evidenceLines() == null ? List.of() : request.evidenceLines();
    if (requestedLines.isEmpty()) {
      item.setDecisionEvidenceJson(null);
      if (EvidenceJson.confirmedEvidence(item).isEmpty()) {
        throw invalidEvidence("must cite at least one source line for a violation");
      }
      return;
    }

    String sourceCode =
        submissionRepository
            .findById(item.getId().getSubmissionId())
            .map(Submission::getSourceCode)
            .orElse("");
    String[] sourceLines = sourceCode.split("\\R", -1);
    TreeSet<Integer> distinctLines = new TreeSet<>();
    for (Integer line : requestedLines) {
      if (line == null || line < 1 || line > sourceLines.length) {
        throw invalidEvidence("must be source line numbers between 1 and " + sourceLines.length);
      }
      distinctLines.add(line);
    }
    item.setDecisionEvidenceJson(
        EvidenceJson.write(
            distinctLines.stream()
                .map(line -> new EvidenceLine(line, sourceLines[line - 1].trim()))
                .toList()));
  }

  private static ProblemException invalidEvidence(String message) {
    return new ProblemException(
        ProblemKind.VALIDATION, List.of(FieldErrorItem.forPointer("/evidenceLines", message)));
  }

  private void recalculateCountedScoreIfPrePublish(int labId, CountedSubmission counted) {
    if (publicationRepository.existsById(labId)) {
      return;
    }
    Optional<Submission> submissionOpt = submissionRepository.findById(counted.getId());
    if (submissionOpt.isEmpty()) {
      return;
    }
    Map<String, LabConstraint> constraintsById = loadConstraintsById(labId);
    List<ReviewItem> items = reviewItemRepository.findByIdSubmissionId(counted.getId());
    int totalDeduction = 0;
    for (ReviewItem r : items) {
      if ("violation".equals(r.getDecision())) {
        LabConstraint c = constraintsById.get(r.getId().getConstraintId());
        if (c != null) {
          totalDeduction += c.getDeductionTenths();
        }
      }
    }
    int baseScore = submissionOpt.get().getScoreTenths();
    counted.setScoreTenths(Math.max(0, baseScore - totalDeduction));
    countedSubmissionRepository.saveAndFlush(counted);
  }

  private Lab requireOwnedLab(int labId, CustomUserDetails taUser) {
    Lab lab =
        labRepository
            .findById(labId)
            .orElseThrow(() -> new ProblemException(ProblemKind.NOT_FOUND));
    if (!taClassRepository.existsByIdTaIdAndIdClassId(taUser.getEmail(), lab.getClassId())) {
      throw new ProblemException(ProblemKind.NOT_FOUND);
    }
    return lab;
  }

  private Map<String, LabConstraint> loadConstraintsById(int labId) {
    Map<String, LabConstraint> map = new HashMap<>();
    for (LabConstraint c : labConstraintRepository.findByIdLabIdOrderByIdConstraintIdAsc(labId)) {
      map.put(c.getId().getConstraintId(), c);
    }
    return map;
  }

  private ReviewItemResponse toResponse(
      int labId, ReviewItem item, Map<String, LabConstraint> constraintsById) {
    int submissionId = item.getId().getSubmissionId();
    String constraintId = item.getId().getConstraintId();

    CountedSubmission counted = countedSubmissionRepository.findById(submissionId).orElse(null);
    Submission submission = submissionRepository.findById(submissionId).orElse(null);

    String studentId =
        submission != null
            ? submission.getStudent().getId().toString()
            : (counted != null ? counted.getStudentId() : "");
    String sourceCode = submission != null ? submission.getSourceCode() : "";
    String strippedCode =
        submission != null && submission.getStrippedCode() != null
            ? submission.getStrippedCode()
            : sourceCode;

    LabConstraint constraint =
        constraintsById.getOrDefault(
            constraintId,
            labConstraintRepository
                .findById(LabConstraintId.builder().labId(labId).constraintId(constraintId).build())
                .orElse(null));

    String constraintType = constraint != null ? constraint.getConstraintType() : "semantic";
    String constraintDescription = constraint != null ? constraint.getDescription() : constraintId;
    int deductionTenths = constraint != null ? constraint.getDeductionTenths() : 0;

    List<EvidenceLine> evidence = EvidenceJson.parse(item.getEvidenceJson());

    return new ReviewItemResponse(
        submissionId,
        labId,
        studentId,
        constraintId,
        constraintType,
        constraintDescription,
        deductionTenths,
        item.getVerdict(),
        item.getSource(),
        evidence,
        item.getGuardrailReason(),
        Boolean.TRUE.equals(item.getSampledPass()),
        item.getDecision(),
        item.getDecidedBy(),
        item.getDecidedAt() != null ? item.getDecidedAt().toInstant().toString() : null,
        EvidenceJson.parse(item.getDecisionEvidenceJson()),
        item.getDecisionNote(),
        sourceCode,
        strippedCode);
  }
}

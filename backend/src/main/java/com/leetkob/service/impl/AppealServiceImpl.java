package com.leetkob.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leetkob.dto.appeal.AppealDecisionItem;
import com.leetkob.dto.appeal.AppealResponse;
import com.leetkob.dto.appeal.CreateAppealRequest;
import com.leetkob.dto.appeal.DecideAppealRequest;
import com.leetkob.dto.publish.FieldErrorItem;
import com.leetkob.dto.publish.PublicationReceipt;
import com.leetkob.entity.Appeal;
import com.leetkob.entity.AppealDecision;
import com.leetkob.entity.Lab;
import com.leetkob.entity.LabConstraint;
import com.leetkob.entity.Publication;
import com.leetkob.entity.PublishedMark;
import com.leetkob.entity.ReviewItem;
import com.leetkob.entity.Submission;
import com.leetkob.entity.User;
import com.leetkob.entity.id.LabConstraintId;
import com.leetkob.entity.id.PublishedMarkId;
import com.leetkob.entity.id.ReviewItemId;
import com.leetkob.exception.problem.ProblemException;
import com.leetkob.exception.problem.ProblemKind;
import com.leetkob.repository.AppealDecisionRepository;
import com.leetkob.repository.AppealRepository;
import com.leetkob.repository.ClassMemberRepository;
import com.leetkob.repository.LabConstraintRepository;
import com.leetkob.repository.LabRepository;
import com.leetkob.repository.PublicationRepository;
import com.leetkob.repository.PublishedMarkRepository;
import com.leetkob.repository.ReviewItemRepository;
import com.leetkob.repository.SubmissionRepository;
import com.leetkob.repository.TaClassRepository;
import com.leetkob.repository.UserRepository;
import com.leetkob.security.CustomUserDetails;
import com.leetkob.service.AppealService;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AppealServiceImpl implements AppealService {

  private static final Set<String> VALID_DECISION_STATUSES = Set.of("accepted", "rejected");

  /** Appeals are open for 7 days after publication (FAQ-13). */
  private static final Duration APPEAL_WINDOW = Duration.ofDays(7);

  private final AppealRepository appealRepository;
  private final AppealDecisionRepository appealDecisionRepository;
  private final LabRepository labRepository;
  private final SubmissionRepository submissionRepository;
  private final LabConstraintRepository labConstraintRepository;
  private final PublicationRepository publicationRepository;
  private final PublishedMarkRepository publishedMarkRepository;
  private final ReviewItemRepository reviewItemRepository;
  private final TaClassRepository taClassRepository;
  private final ClassMemberRepository classMemberRepository;
  private final UserRepository userRepository;
  private final ObjectMapper objectMapper;

  @Override
  @Transactional(readOnly = true)
  public List<AppealResponse> listAppeals(int labId, CustomUserDetails user) {
    Lab lab =
        labRepository
            .findById(labId)
            .orElseThrow(() -> new ProblemException(ProblemKind.NOT_FOUND));

    if ("ta".equals(user.getRole())) {
      if (!taClassRepository.existsByIdTaIdAndIdClassId(user.getEmail(), lab.getClassId())) {
        throw new ProblemException(ProblemKind.NOT_FOUND);
      }
      return appealRepository.findByLabIdOrderByCreatedAtDescIdDesc(labId).stream()
          .map(this::toResponse)
          .toList();
    }

    if (!classMemberRepository.existsByIdClassIdAndIdUserId(lab.getClassId(), user.getId())) {
      throw new ProblemException(ProblemKind.NOT_FOUND);
    }
    return appealRepository
        .findByLabIdAndStudentIdOrderByCreatedAtDescIdDesc(labId, user.getId())
        .stream()
        .map(this::toResponse)
        .toList();
  }

  @Override
  @Transactional
  public AppealResponse createAppeal(
      int submissionId, CreateAppealRequest request, CustomUserDetails studentUser) {
    Submission submission =
        submissionRepository
            .findById(submissionId)
            .orElseThrow(() -> new ProblemException(ProblemKind.NOT_FOUND));

    if (!submission.getStudent().getId().equals(studentUser.getId())) {
      throw new ProblemException(ProblemKind.NOT_FOUND);
    }

    int labId = submission.getLab().getId();
    Publication publication =
        publicationRepository
            .findById(labId)
            .orElseThrow(() -> new ProblemException(ProblemKind.APPEAL_BEFORE_PUBLISH));

    if (request == null) {
      throw new ProblemException(
          ProblemKind.VALIDATION, List.of(FieldErrorItem.forPointer("", "must be a JSON object")));
    }

    List<FieldErrorItem> errors = new ArrayList<>();
    String constraintId = request.constraintId() == null ? "" : request.constraintId().trim();
    if (constraintId.isBlank()) {
      errors.add(FieldErrorItem.forPointer("/constraintId", "must not be blank"));
    }
    String reason = request.reason() == null ? "" : request.reason().trim();
    if (reason.isBlank()) {
      errors.add(FieldErrorItem.forPointer("/reason", "must not be blank"));
    }
    if (!errors.isEmpty()) {
      throw new ProblemException(ProblemKind.VALIDATION, errors);
    }

    if (appealRepository.existsBySubmissionIdAndConstraintId(submissionId, constraintId)) {
      throw new ProblemException(ProblemKind.APPEAL_ALREADY_EXISTS);
    }

    if (Instant.now().isAfter(publishedAt(publication).plus(APPEAL_WINDOW))) {
      throw new ProblemException(ProblemKind.APPEAL_WINDOW_CLOSED);
    }

    boolean isPublishedDeduction =
        reviewItemRepository
            .findById(
                ReviewItemId.builder()
                    .submissionId(submissionId)
                    .constraintId(constraintId)
                    .build())
            .filter(item -> "violation".equals(item.getDecision()))
            .isPresent();
    if (!isPublishedDeduction) {
      throw new ProblemException(
          ProblemKind.VALIDATION,
          List.of(
              FieldErrorItem.forPointer(
                  "/constraintId", "must be a deduction applied to this submission")));
    }

    Appeal saved =
        appealRepository.saveAndFlush(
            Appeal.builder()
                .lab(submission.getLab())
                .submission(submission)
                .student(userRepository.getReferenceById(studentUser.getId()))
                .constraintId(constraintId)
                .reason(reason)
                .status("pending")
                .build());
    return toResponse(saved);
  }

  @Override
  @Transactional
  public AppealResponse decideAppeal(
      long appealId, DecideAppealRequest request, CustomUserDetails taUser) {
    Appeal appeal =
        appealRepository
            .findById(appealId)
            .orElseThrow(() -> new ProblemException(ProblemKind.NOT_FOUND));

    if (!taClassRepository.existsByIdTaIdAndIdClassId(
        taUser.getEmail(), appeal.getLab().getClassId())) {
      throw new ProblemException(ProblemKind.NOT_FOUND);
    }

    if (request == null) {
      throw new ProblemException(
          ProblemKind.VALIDATION, List.of(FieldErrorItem.forPointer("", "must be a JSON object")));
    }

    List<FieldErrorItem> errors = new ArrayList<>();
    String status = request.status() == null ? "" : request.status().trim();
    if (!VALID_DECISION_STATUSES.contains(status)) {
      errors.add(FieldErrorItem.forPointer("/status", "must be accepted or rejected"));
    }
    String decisionReason = request.decisionReason() == null ? "" : request.decisionReason().trim();
    if (decisionReason.isBlank()) {
      errors.add(FieldErrorItem.forPointer("/decisionReason", "must not be blank"));
    }
    if (!errors.isEmpty()) {
      throw new ProblemException(ProblemKind.VALIDATION, errors);
    }

    boolean isRepeat =
        status.equals(appeal.getStatus()) && decisionReason.equals(appeal.getDecisionReason());
    if (isRepeat) {
      return toResponse(appeal);
    }

    int labId = appeal.getLab().getId();
    int submissionId = appeal.getSubmission().getId();
    PublishedMark mark =
        publishedMarkRepository
            .findByIdForUpdate(
                PublishedMarkId.builder().labId(labId).submissionId(submissionId).build())
            .orElseThrow(() -> new ProblemException(ProblemKind.CONFLICT));

    User decidedBy = userRepository.getReferenceById(taUser.getId());
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    int scoreBefore = mark.getScoreTenths();

    updateDeduction(appeal, status, taUser.getEmail(), now);
    int scoreAfter = calculateMark(labId, appeal.getSubmission());
    mark.setScoreTenths(scoreAfter);
    publishedMarkRepository.saveAndFlush(mark);

    appeal.setStatus(status);
    appeal.setDecisionReason(decisionReason);
    appeal.setDecidedBy(decidedBy);
    appeal.setDecidedAt(now);
    Appeal saved = appealRepository.saveAndFlush(appeal);

    appealDecisionRepository.saveAndFlush(
        AppealDecision.builder()
            .appeal(saved)
            .status(status)
            .reason(decisionReason)
            .decidedBy(decidedBy)
            .decidedAt(now)
            .scoreBeforeTenths(scoreBefore)
            .scoreAfterTenths(scoreAfter)
            .build());

    return toResponse(saved);
  }

  /** Accepting removes the deduction; rejecting an accepted appeal puts it back. */
  private void updateDeduction(Appeal appeal, String status, String taEmail, OffsetDateTime now) {
    boolean accept = "accepted".equals(status);
    if (!accept && !"accepted".equals(appeal.getStatus())) {
      return;
    }
    ReviewItem item =
        reviewItemRepository
            .findById(
                ReviewItemId.builder()
                    .submissionId(appeal.getSubmission().getId())
                    .constraintId(appeal.getConstraintId())
                    .build())
            .orElseThrow(() -> new ProblemException(ProblemKind.CONFLICT));
    item.setDecision(accept ? "pass" : "violation");
    item.setDecidedBy(taEmail);
    item.setDecidedAt(now);
    reviewItemRepository.saveAndFlush(item);
  }

  /**
   * Recomputes the mark from the remaining deductions (FAQ-11) instead of adding points back, so
   * repeated or reversed decisions and marks floored at 0 always end at the right value.
   */
  private int calculateMark(int labId, Submission submission) {
    int totalDeduction = 0;
    for (ReviewItem item : reviewItemRepository.findByIdSubmissionId(submission.getId())) {
      if ("violation".equals(item.getDecision())) {
        totalDeduction +=
            labConstraintRepository
                .findById(
                    LabConstraintId.builder()
                        .labId(labId)
                        .constraintId(item.getId().getConstraintId())
                        .build())
                .map(LabConstraint::getDeductionTenths)
                .orElse(0);
      }
    }
    return Math.max(0, submission.getScoreTenths() - totalDeduction);
  }

  private Instant publishedAt(Publication publication) {
    try {
      return Instant.parse(
          objectMapper.readValue(publication.getReceipt(), PublicationReceipt.class).publishedAt());
    } catch (JsonProcessingException | DateTimeParseException e) {
      throw new ProblemException(ProblemKind.INTERNAL);
    }
  }

  private AppealResponse toResponse(Appeal appeal) {
    int labId = appeal.getLab().getId();
    LabConstraint constraint =
        labConstraintRepository
            .findById(
                LabConstraintId.builder()
                    .labId(labId)
                    .constraintId(appeal.getConstraintId())
                    .build())
            .orElse(null);

    String constraintDescription =
        constraint != null ? constraint.getDescription() : appeal.getConstraintId();
    int deductionTenths = constraint != null ? constraint.getDeductionTenths() : 0;

    String decidedBy = appeal.getDecidedBy() != null ? appeal.getDecidedBy().getEmail() : null;
    String decidedAt =
        appeal.getDecidedAt() != null ? appeal.getDecidedAt().toInstant().toString() : null;
    String createdAt =
        appeal.getCreatedAt() != null
            ? appeal.getCreatedAt().toInstant().toString()
            : Instant.now().toString();

    return new AppealResponse(
        appeal.getId(),
        labId,
        appeal.getSubmission().getId(),
        appeal.getStudent().getId().toString(),
        appeal.getConstraintId(),
        constraintDescription,
        deductionTenths,
        appeal.getReason(),
        appeal.getStatus(),
        appeal.getDecisionReason(),
        decidedBy,
        decidedAt,
        createdAt,
        loadHistory(appeal.getId()));
  }

  private List<AppealDecisionItem> loadHistory(long appealId) {
    return appealDecisionRepository.findByAppealIdOrderByIdAsc(appealId).stream()
        .map(
            decision ->
                new AppealDecisionItem(
                    decision.getStatus(),
                    decision.getReason(),
                    decision.getDecidedBy().getEmail(),
                    decision.getDecidedAt().toInstant().toString(),
                    decision.getScoreBeforeTenths(),
                    decision.getScoreAfterTenths()))
        .toList();
  }
}

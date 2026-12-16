package com.leetkob.repository;

import com.leetkob.entity.ReviewItem;
import com.leetkob.entity.id.ReviewItemId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewItemRepository extends JpaRepository<ReviewItem, ReviewItemId> {

  @Modifying
  @Query("DELETE FROM ReviewItem r WHERE r.id.submissionId = :submissionId")
  void deleteBySubmissionId(@Param("submissionId") int submissionId);

  @Query(
      """
      SELECT COUNT(r)
      FROM ReviewItem r
      JOIN CountedSubmission s ON s.id = r.id.submissionId
      WHERE s.labId = :labId AND r.inQueue = true AND r.decision IS NULL
      """)
  long countPendingInQueueByLabId(@Param("labId") int labId);

  @Query(
      """
      SELECT r
      FROM ReviewItem r
      JOIN CountedSubmission s ON s.id = r.id.submissionId
      WHERE s.labId = :labId AND r.inQueue = true
      ORDER BY CASE WHEN r.decision IS NULL THEN 0 ELSE 1 END, r.id.submissionId ASC, r.id.constraintId ASC
      """)
  List<ReviewItem> findInQueueByLabId(@Param("labId") int labId);

  @Query(
      """
      SELECT r
      FROM ReviewItem r
      JOIN CountedSubmission s ON s.id = r.id.submissionId
      WHERE s.labId = :labId AND r.verdict = 'pass'
      ORDER BY r.id.submissionId ASC, r.id.constraintId ASC
      """)
  List<ReviewItem> findPassItemsByLabId(@Param("labId") int labId);

  List<ReviewItem> findByIdSubmissionId(int submissionId);

  long countByVerdict(String verdict);
}

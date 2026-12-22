package com.leetkob.repository;

import com.leetkob.entity.AppealDecision;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppealDecisionRepository extends JpaRepository<AppealDecision, Long> {

  List<AppealDecision> findByAppealIdOrderByIdAsc(long appealId);
}

package com.leetkob.repository;

import com.leetkob.entity.PublishedMark;
import com.leetkob.entity.id.PublishedMarkId;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PublishedMarkRepository extends JpaRepository<PublishedMark, PublishedMarkId> {

  /** Serialises mark changes of one submission for the rest of the current transaction. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT m FROM PublishedMark m WHERE m.id = :id")
  Optional<PublishedMark> findByIdForUpdate(@Param("id") PublishedMarkId id);
}

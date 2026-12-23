package com.leetkob.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Append-only record of one accept/reject decision on an appeal. */
@Entity
@Table(name = "appeal_decisions")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppealDecision {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "appeal_id", nullable = false, updatable = false)
  private Appeal appeal;

  @Column(nullable = false, updatable = false, length = 16)
  private String status;

  @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
  private String reason;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "decided_by", nullable = false, updatable = false)
  private User decidedBy;

  @Column(name = "decided_at", nullable = false, updatable = false)
  private OffsetDateTime decidedAt;

  @Column(name = "score_before_tenths", updatable = false)
  private Integer scoreBeforeTenths;

  @Column(name = "score_after_tenths", updatable = false)
  private Integer scoreAfterTenths;
}

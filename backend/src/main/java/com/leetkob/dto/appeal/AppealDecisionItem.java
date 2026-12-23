package com.leetkob.dto.appeal;

/** One entry of the append-only decision history of an appeal. */
public record AppealDecisionItem(
    String status,
    String reason,
    String decidedBy,
    String decidedAt,
    Integer scoreBeforeTenths,
    Integer scoreAfterTenths) {}

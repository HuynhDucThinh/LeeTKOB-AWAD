package com.leetkob.dto.review;

import java.util.List;

/**
 * TA decision on one verdict. {@code evidenceLines} are 1-based source lines; they are required for
 * a violation unless the checker already cited lines for the same violation (FAQ-09).
 */
public record SubmitTaDecisionRequest(String decision, List<Integer> evidenceLines, String note) {}

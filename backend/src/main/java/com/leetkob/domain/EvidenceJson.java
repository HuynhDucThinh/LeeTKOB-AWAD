package com.leetkob.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leetkob.checker.EvidenceLine;
import com.leetkob.entity.ReviewItem;
import java.util.List;

/** Reads and writes the evidence lines stored as JSON on review items. */
public final class EvidenceJson {

  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final TypeReference<List<EvidenceLine>> LIST_TYPE = new TypeReference<>() {};

  private EvidenceJson() {}

  public static List<EvidenceLine> parse(String json) {
    if (json == null || json.isBlank()) {
      return List.of();
    }
    try {
      List<EvidenceLine> lines = MAPPER.readValue(json, LIST_TYPE);
      return lines != null ? lines : List.of();
    } catch (JsonProcessingException e) {
      return List.of();
    }
  }

  public static String write(List<EvidenceLine> lines) {
    try {
      return MAPPER.writeValueAsString(lines);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Evidence lines could not be serialised", e);
    }
  }

  /**
   * Evidence behind a confirmed violation: the lines the TA pointed at, otherwise the lines the
   * checker cited for the same violation. Lines attached to any other verdict are only suspicions
   * and are never presented as evidence.
   */
  public static List<EvidenceLine> confirmedEvidence(ReviewItem item) {
    List<EvidenceLine> chosenByTa = parse(item.getDecisionEvidenceJson());
    if (!chosenByTa.isEmpty()) {
      return chosenByTa;
    }
    return "violation".equals(item.getVerdict()) ? parse(item.getEvidenceJson()) : List.of();
  }
}

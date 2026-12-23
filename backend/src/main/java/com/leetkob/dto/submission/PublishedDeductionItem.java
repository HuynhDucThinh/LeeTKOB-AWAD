package com.leetkob.dto.submission;

import com.leetkob.checker.EvidenceLine;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublishedDeductionItem {

  private String constraintId;
  private String verdict;
  private Integer deductionTenths;
  private String description;

  /** Source lines proving the violation (FAQ-08). */
  private List<EvidenceLine> evidence;

  /** Why the deduction applies (FAQ-08). */
  private String reason;
}

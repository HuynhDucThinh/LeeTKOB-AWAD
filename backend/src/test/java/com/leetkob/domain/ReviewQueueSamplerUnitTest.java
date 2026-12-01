package com.leetkob.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ReviewQueueSamplerUnitTest {

  @Test
  void violationsAndUnsureAlwaysEnterQueueWithoutSampledPassFlag() {
    ReviewQueueSampler sampler = new ReviewQueueSampler(42L);
    for (int i = 0; i < 100; i++) {
      ReviewQueueSampler.SamplingOutcome violation = sampler.evaluate("violation");
      assertTrue(violation.inQueue());
      assertFalse(violation.sampledPass());

      ReviewQueueSampler.SamplingOutcome unsure = sampler.evaluate("unsure");
      assertTrue(unsure.inQueue());
      assertFalse(unsure.sampledPass());
    }
  }

  @Test
  void requiredPassSampleCountRoundsUpTenPercentExactly() {
    assertEquals(0, ReviewQueueSampler.requiredPassSampleCount(0));
    assertEquals(1, ReviewQueueSampler.requiredPassSampleCount(1));
    assertEquals(1, ReviewQueueSampler.requiredPassSampleCount(5));
    assertEquals(1, ReviewQueueSampler.requiredPassSampleCount(10));
    assertEquals(2, ReviewQueueSampler.requiredPassSampleCount(11));
    assertEquals(2, ReviewQueueSampler.requiredPassSampleCount(20));
    assertEquals(3, ReviewQueueSampler.requiredPassSampleCount(21));
    assertEquals(8, ReviewQueueSampler.requiredPassSampleCount(80));
    assertEquals(9, ReviewQueueSampler.requiredPassSampleCount(81));
  }

  @Test
  void passSamplingWithFixedSeedSelectsCeilTenPercentRandomlyNotFirstOnes() {
    List<String> tenPasses = IntStream.range(0, 10).mapToObj(i -> "pass-" + i).toList();
    List<String> twentyPasses = IntStream.range(0, 20).mapToObj(i -> "pass-" + i).toList();

    // Fixed seed determinism for 1..10 passes -> exactly 1 sampled item
    List<String> sample10RunA = new ReviewQueueSampler(20261202L).selectPassSample(tenPasses);
    List<String> sample10RunB = new ReviewQueueSampler(20261202L).selectPassSample(tenPasses);
    assertEquals(1, sample10RunA.size());
    assertEquals(sample10RunA, sample10RunB);

    // Fixed seed determinism for 11..20 passes -> exactly 2 distinct sampled items
    List<String> sample20RunA = new ReviewQueueSampler(20261202L).selectPassSample(twentyPasses);
    List<String> sample20RunB = new ReviewQueueSampler(20261202L).selectPassSample(twentyPasses);
    assertEquals(2, sample20RunA.size());
    assertEquals(2, Set.copyOf(sample20RunA).size());
    assertEquals(sample20RunA, sample20RunB);

    // Different seeds draw different samples and do not always pick the first indices (0, 1)
    Set<List<String>> distinctSamples = new HashSet<>();
    boolean pickedNonFirst = false;
    for (long seed = 1L; seed <= 20L; seed++) {
      List<String> sample = new ReviewQueueSampler(seed).selectPassSample(twentyPasses);
      assertEquals(2, sample.size());
      distinctSamples.add(sample);
      if (!Set.of("pass-0", "pass-1").equals(Set.copyOf(sample))) {
        pickedNonFirst = true;
      }
    }
    assertTrue(distinctSamples.size() > 1, "Different seeds must produce different samples");
    assertTrue(pickedNonFirst, "Server sampling must not simply pick the first items");
    assertNotEquals(
        new ReviewQueueSampler(1L).selectPassSample(twentyPasses),
        new ReviewQueueSampler(2L).selectPassSample(twentyPasses));
  }

  @Test
  void selectAdditionalPassSamplesTopsUpOnlyWhenCeilThresholdIncreases() {
    List<String> remaining14 = IntStream.range(1, 15).mapToObj(i -> "pass-" + i).toList();

    // 10 total passes with 1 already sampled -> ceil(10%) = 1 -> 0 additional needed
    List<String> noTopUp =
        new ReviewQueueSampler(99L).selectAdditionalPassSamples(remaining14, 1, 10);
    assertTrue(noTopUp.isEmpty());

    // 15 total passes with 1 already sampled -> ceil(10%) = 2 -> 1 additional needed
    List<String> oneTopUp =
        new ReviewQueueSampler(99L).selectAdditionalPassSamples(remaining14, 1, 15);
    assertEquals(1, oneTopUp.size());
    assertTrue(remaining14.contains(oneTopUp.get(0)));
  }
}

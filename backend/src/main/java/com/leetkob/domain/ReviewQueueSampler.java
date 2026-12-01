package com.leetkob.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Human-in-the-loop review queue sampling policy (H1): every {@code violation} and {@code unsure}
 * verdict always enters the TA review queue; {@code pass} verdicts are sampled randomly at 10%
 * rounded up ({@code ceil(0.10 * N)}) across the lab's pass pool so TAs can spot-check false
 * negatives without always picking the first submissions. Supports fixed-seed {@link Random} for
 * deterministic tests.
 */
public final class ReviewQueueSampler {

  public static final double PASS_SAMPLE_RATE = 0.10;
  private static final int PASS_SAMPLE_DENOMINATOR = 10;

  private final Random random;

  public ReviewQueueSampler() {
    this(null);
  }

  public ReviewQueueSampler(long seed) {
    this(new Random(seed));
  }

  private ReviewQueueSampler(Random random) {
    this.random = random;
  }

  /**
   * Exact integer ceiling of 10% of {@code totalPassCount}: {@code 0 -> 0}, {@code 1..10 -> 1},
   * {@code 11..20 -> 2}, {@code 80 -> 8}, {@code 81 -> 9}.
   */
  public static int requiredPassSampleCount(int totalPassCount) {
    if (totalPassCount <= 0) {
      return 0;
    }
    return (totalPassCount + PASS_SAMPLE_DENOMINATOR - 1) / PASS_SAMPLE_DENOMINATOR;
  }

  /**
   * Evaluates immediate queue membership for a single newly judged verdict. {@code violation} and
   * {@code unsure} always enter the queue immediately; {@code pass} verdicts remain unqueued until
   * lab-level {@code ceil(10%)} random pool sampling draws them so the first submission is not
   * systematically selected.
   */
  public SamplingOutcome evaluate(String verdict) {
    if ("violation".equals(verdict) || "unsure".equals(verdict)) {
      return new SamplingOutcome(true, false);
    }
    if ("pass".equals(verdict)) {
      return new SamplingOutcome(false, false);
    }
    return new SamplingOutcome(true, false);
  }

  /** Draws a random {@code ceil(10%)} subset from the full list of pass verdicts. */
  public <T> List<T> selectPassSample(List<T> passItems) {
    if (passItems == null || passItems.isEmpty()) {
      return List.of();
    }
    return selectAdditionalPassSamples(passItems, 0, passItems.size());
  }

  /**
   * Draws only the additional random pass items needed to reach {@code ceil(10% * totalPassCount)}
   * while preserving items that were already sampled into the review queue.
   */
  public <T> List<T> selectAdditionalPassSamples(
      List<T> unsampledCandidates, int alreadySampledCount, int totalPassCount) {
    int targetCount = requiredPassSampleCount(totalPassCount);
    int needed = Math.max(0, targetCount - Math.max(0, alreadySampledCount));
    if (needed == 0 || unsampledCandidates == null || unsampledCandidates.isEmpty()) {
      return List.of();
    }
    List<T> shuffledPool = new ArrayList<>(unsampledCandidates);
    Random rng = random != null ? random : ThreadLocalRandom.current();
    Collections.shuffle(shuffledPool, rng);
    int drawCount = Math.min(needed, shuffledPool.size());
    return List.copyOf(shuffledPool.subList(0, drawCount));
  }

  public record SamplingOutcome(boolean inQueue, boolean sampledPass) {}
}

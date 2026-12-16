package com.leetkob.observability.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Populates SLF4J MDC with {@code traceId} (from W3C {@code traceparent} header or freshly
 * generated) and {@code submissionId} (when present in {@code /v1/submissions/{id}} paths) so every
 * API log line is structured and correlatable.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingMdcFilter extends OncePerRequestFilter {

  public static final String MDC_TRACE_ID = "traceId";
  public static final String MDC_SUBMISSION_ID = "submissionId";
  public static final String MDC_LAB_ID = "labId";
  public static final String MDC_JOB_ID = "jobId";

  private static final Pattern W3C_TRACEPARENT_PATTERN =
      Pattern.compile("^[0-9a-f]{2}-([0-9a-f]{32})-[0-9a-f]{16}-[0-9a-f]{2}$");
  private static final Pattern SUBMISSION_PATH_PATTERN =
      Pattern.compile("^/v1/submissions/(\\d+)(?:/.*)?$");
  private static final Pattern LAB_PATH_PATTERN = Pattern.compile("^/v1/labs/(\\d+)(?:/.*)?$");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String previousTraceId = MDC.get(MDC_TRACE_ID);
    String previousSubmissionId = MDC.get(MDC_SUBMISSION_ID);
    String previousLabId = MDC.get(MDC_LAB_ID);

    try {
      String traceId = extractOrGenerateTraceId(request.getHeader("traceparent"));
      MDC.put(MDC_TRACE_ID, traceId);

      String uri = request.getRequestURI();
      if (uri != null) {
        Matcher submissionMatcher = SUBMISSION_PATH_PATTERN.matcher(uri);
        if (submissionMatcher.matches()) {
          MDC.put(MDC_SUBMISSION_ID, submissionMatcher.group(1));
        }
        Matcher labMatcher = LAB_PATH_PATTERN.matcher(uri);
        if (labMatcher.matches()) {
          MDC.put(MDC_LAB_ID, labMatcher.group(1));
        }
      }

      filterChain.doFilter(request, response);
    } finally {
      restoreOrRemove(MDC_TRACE_ID, previousTraceId);
      restoreOrRemove(MDC_SUBMISSION_ID, previousSubmissionId);
      restoreOrRemove(MDC_LAB_ID, previousLabId);
    }
  }

  public static String extractOrGenerateTraceId(String traceparent) {
    if (traceparent != null && !traceparent.isBlank()) {
      Matcher matcher = W3C_TRACEPARENT_PATTERN.matcher(traceparent.trim().toLowerCase());
      if (matcher.matches()) {
        return matcher.group(1);
      }
    }
    return UUID.randomUUID().toString().replace("-", "");
  }

  private static void restoreOrRemove(String key, String previousValue) {
    if (previousValue != null) {
      MDC.put(key, previousValue);
    } else {
      MDC.remove(key);
    }
  }
}

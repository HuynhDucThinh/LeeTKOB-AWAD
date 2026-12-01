package com.leetkob.checker.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Builder;

/**
 * Production {@link LlmClient} using Java 21 {@link HttpClient} against OpenAI-compatible Chat
 * Completions endpoints (defaulting to Groq {@code openai/gpt-oss-120b}). Enforces strict
 * connect/request timeouts (G3), retries transient network I/O and HTTP 429/503 errors with bounded
 * backoff, extracts real provider request IDs and token counts, and never logs API keys.
 */
public class GroqLlmClient implements LlmClient {

  public static final String DEFAULT_PROVIDER = "groq";
  public static final String DEFAULT_MODEL = "openai/gpt-oss-120b";
  public static final URI GROQ_CHAT_COMPLETIONS_URI =
      URI.create("https://api.groq.com/openai/v1/chat/completions");
  public static final URI OPENAI_CHAT_COMPLETIONS_URI =
      URI.create("https://api.openai.com/v1/chat/completions");

  private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(15);
  private static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(30);
  private static final int DEFAULT_MAX_TOKENS = 2048;
  private static final int DEFAULT_MAX_RETRIES = 6;
  private static final long DEFAULT_INITIAL_BACKOFF_MS = 2000L;
  private static final long MAX_RETRY_DELAY_MS = 65_000L;
  private static final int MIN_REMAINING_TOKENS_BEFORE_PACE = 2_000;
  private static final Pattern DURATION_PART_PATTERN =
      Pattern.compile("(\\d+(?:\\.\\d+)?)(ms|s|m|h)");

  private final String provider;
  private final String model;
  private final String apiKey;
  private final URI endpointUri;
  private final Duration requestTimeout;
  private final int maxTokens;
  private final int maxRetries;
  private final long initialBackoffMs;
  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;
  private volatile long nextAllowedRequestNanos = 0L;

  @Builder
  public GroqLlmClient(
      String provider,
      String model,
      String apiKey,
      URI endpointUri,
      String baseUrl,
      Map<String, String> environment,
      Duration connectTimeout,
      Duration requestTimeout,
      Integer maxTokens,
      Integer maxRetries,
      Long initialBackoffMs,
      HttpClient httpClient,
      ObjectMapper objectMapper) {
    this.provider =
        (provider == null || provider.isBlank())
            ? DEFAULT_PROVIDER
            : provider.trim().toLowerCase(Locale.ROOT);
    this.model = (model == null || model.isBlank()) ? DEFAULT_MODEL : model.trim();
    this.apiKey = apiKey == null ? "" : apiKey.trim();
    this.endpointUri = resolveEndpointUri(endpointUri, baseUrl, this.provider);
    Duration effectiveConnectTimeout =
        connectTimeout != null ? connectTimeout : DEFAULT_CONNECT_TIMEOUT;
    this.requestTimeout = requestTimeout != null ? requestTimeout : DEFAULT_REQUEST_TIMEOUT;
    this.maxTokens = (maxTokens != null && maxTokens > 0) ? maxTokens : DEFAULT_MAX_TOKENS;
    this.maxRetries = maxRetries != null ? Math.max(maxRetries, 0) : DEFAULT_MAX_RETRIES;
    this.initialBackoffMs =
        initialBackoffMs != null ? Math.max(initialBackoffMs, 10L) : DEFAULT_INITIAL_BACKOFF_MS;
    Map<String, String> effectiveEnv = environment != null ? environment : System.getenv();
    this.httpClient =
        httpClient != null
            ? httpClient
            : buildDefaultHttpClient(effectiveConnectTimeout, this.endpointUri, effectiveEnv);
    this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
  }

  @Override
  public String providerName() {
    return provider;
  }

  @Override
  public String modelName() {
    return model;
  }

  @Override
  public LlmRawResponse evaluateConstraint(LlmPromptPayload payload) {
    Objects.requireNonNull(payload, "payload must not be null");
    if (apiKey.isEmpty()) {
      throw new LlmProviderException(
          provider,
          model,
          0,
          0,
          "MODEL_API_KEY is missing or blank; refusing unauthenticated LLM call");
    }

    String requestBody = buildChatCompletionsRequestBody(payload);
    HttpRequest httpRequest =
        HttpRequest.newBuilder()
            .uri(endpointUri)
            .timeout(requestTimeout)
            .header("Authorization", "Bearer " + apiKey)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", "leetkob-checker/1.0")
            .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
            .build();

    awaitRateLimitWindowIfNeeded();

    long startNanos = System.nanoTime();
    HttpResponse<String> response = null;
    for (int attempt = 0; attempt <= maxRetries; attempt++) {
      try {
        response =
            httpClient.send(
                httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
      } catch (HttpTimeoutException timeoutEx) {
        int latencyMs = elapsedMillis(startNanos);
        throw new LlmTimeoutException(
            provider,
            model,
            latencyMs,
            "LLM request timed out after " + latencyMs + " ms",
            timeoutEx);
      } catch (InterruptedException interruptedEx) {
        Thread.currentThread().interrupt();
        int latencyMs = elapsedMillis(startNanos);
        throw new LlmProviderException(
            provider, model, 0, latencyMs, "LLM request interrupted", interruptedEx);
      } catch (IOException ioEx) {
        if (attempt < maxRetries) {
          sleepBeforeRetry(null, attempt, startNanos, 0, "Interrupted during I/O retry backoff");
          continue;
        }
        int latencyMs = elapsedMillis(startNanos);
        throw new LlmProviderException(
            provider, model, 0, latencyMs, "LLM network I/O failure", ioEx);
      }

      int status = response.statusCode();
      boolean isRetryableRateOrServiceLimit = status == 429 || status == 503;
      if (!isRetryableRateOrServiceLimit || attempt == maxRetries) {
        break;
      }

      sleepBeforeRetry(
          response.headers(), attempt, startNanos, status, "Interrupted during rate-limit backoff");
    }

    Objects.requireNonNull(response, "HTTP response must be populated after retry loop");
    int latencyMs = elapsedMillis(startNanos);
    int statusCode = response.statusCode();
    if (statusCode < 200 || statusCode >= 300) {
      String errorCode = extractSafeErrorSummary(response.body());
      throw new LlmProviderException(
          provider,
          model,
          statusCode,
          latencyMs,
          "LLM provider returned HTTP status "
              + statusCode
              + (errorCode.isEmpty() ? "" : " (" + errorCode + ")"));
    }

    recordAdaptivePacingHint(response.headers());
    return parseCompletionResponse(response.body(), response.headers(), latencyMs);
  }

  private void awaitRateLimitWindowIfNeeded() {
    long waitNanos = nextAllowedRequestNanos - System.nanoTime();
    if (waitNanos <= 0L) {
      return;
    }
    long waitMs = Math.min(TimeUnit.NANOSECONDS.toMillis(waitNanos) + 1L, MAX_RETRY_DELAY_MS);
    try {
      Thread.sleep(waitMs);
    } catch (InterruptedException interruptedEx) {
      Thread.currentThread().interrupt();
      throw new LlmProviderException(
          provider, model, 429, 0, "Interrupted during adaptive rate-limit pacing", interruptedEx);
    }
  }

  private void recordAdaptivePacingHint(HttpHeaders headers) {
    if (headers == null) {
      return;
    }
    String remainingRaw = headers.firstValue("x-ratelimit-remaining-tokens").orElse("").trim();
    if (remainingRaw.isEmpty()) {
      return;
    }
    int remainingTokens;
    try {
      remainingTokens = Integer.parseInt(remainingRaw);
    } catch (NumberFormatException ignore) {
      return;
    }
    if (remainingTokens >= MIN_REMAINING_TOKENS_BEFORE_PACE) {
      return;
    }
    long resetMs =
        parseDurationMillis(headers.firstValue("x-ratelimit-reset-tokens").orElse("").trim());
    if (resetMs > 0L) {
      long boundedDelayMs = Math.min(resetMs + 250L, MAX_RETRY_DELAY_MS);
      nextAllowedRequestNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(boundedDelayMs);
    }
  }

  private void sleepBeforeRetry(
      HttpHeaders headers, int attempt, long startNanos, int statusCode, String interruptMessage) {
    long sleepMs = computeRetryDelayMs(headers, attempt);
    try {
      Thread.sleep(sleepMs);
    } catch (InterruptedException interruptedEx) {
      Thread.currentThread().interrupt();
      int latencyMs = elapsedMillis(startNanos);
      throw new LlmProviderException(
          provider, model, statusCode, latencyMs, interruptMessage, interruptedEx);
    }
  }

  private long computeRetryDelayMs(HttpHeaders headers, int attempt) {
    if (headers != null) {
      long retryAfterMs = parseDurationMillis(headers.firstValue("retry-after").orElse("").trim());
      if (retryAfterMs > 0L) {
        return Math.min(retryAfterMs + 250L, MAX_RETRY_DELAY_MS);
      }
      long resetTokensMs =
          parseDurationMillis(headers.firstValue("x-ratelimit-reset-tokens").orElse("").trim());
      if (resetTokensMs > 0L) {
        return Math.min(resetTokensMs + 250L, MAX_RETRY_DELAY_MS);
      }
      long resetRequestsMs =
          parseDurationMillis(headers.firstValue("x-ratelimit-reset-requests").orElse("").trim());
      if (resetRequestsMs > 0L) {
        return Math.min(resetRequestsMs + 250L, MAX_RETRY_DELAY_MS);
      }
    }
    long exponential = initialBackoffMs * (1L << Math.min(attempt, 5));
    return Math.min(exponential, MAX_RETRY_DELAY_MS);
  }

  static long parseDurationMillis(String raw) {
    if (raw == null || raw.isBlank()) {
      return -1L;
    }
    String trimmed = raw.trim().toLowerCase(Locale.ROOT);
    try {
      double plainSeconds = Double.parseDouble(trimmed);
      return plainSeconds > 0 ? Math.round(plainSeconds * 1000.0) : -1L;
    } catch (NumberFormatException ignore) {
      // Parse Go-style duration tokens such as "500ms", "7.66s", "1m2.5s"
    }
    Matcher matcher = DURATION_PART_PATTERN.matcher(trimmed);
    double totalMs = 0.0;
    int matchedChars = 0;
    while (matcher.find()) {
      double value = Double.parseDouble(matcher.group(1));
      String unit = matcher.group(2);
      matchedChars += matcher.end() - matcher.start();
      switch (unit) {
        case "ms" -> totalMs += value;
        case "s" -> totalMs += value * 1000.0;
        case "m" -> totalMs += value * 60_000.0;
        case "h" -> totalMs += value * 3_600_000.0;
        default -> {
          return -1L;
        }
      }
    }
    if (matchedChars != trimmed.length() || totalMs <= 0.0) {
      return -1L;
    }
    return Math.round(totalMs);
  }

  private String extractSafeErrorSummary(String responseBody) {
    if (responseBody == null || responseBody.isBlank()) {
      return "";
    }
    try {
      JsonNode errorNode = objectMapper.readTree(responseBody).path("error");
      String type = textOrDefault(errorNode.get("type"), "");
      String code = textOrDefault(errorNode.get("code"), "");
      if (!type.isEmpty() && !code.isEmpty()) {
        return type + ":" + code;
      }
      return !code.isEmpty() ? code : type;
    } catch (IOException ignore) {
      return "";
    }
  }

  private String buildChatCompletionsRequestBody(LlmPromptPayload payload) {
    try {
      ObjectNode root = objectMapper.createObjectNode();
      root.put("model", model);
      root.put("temperature", 0);
      root.put("max_tokens", maxTokens);

      ObjectNode responseFormat = root.putObject("response_format");
      responseFormat.put("type", "json_object");

      ArrayNode messages = root.putArray("messages");
      ObjectNode systemMsg = messages.addObject();
      systemMsg.put("role", "system");
      systemMsg.put("content", payload.systemPrompt());

      ObjectNode userMsg = messages.addObject();
      userMsg.put("role", "user");
      userMsg.put("content", payload.userPrompt());

      return objectMapper.writeValueAsString(root);
    } catch (IOException ex) {
      throw new LlmProviderException(
          provider, model, 0, 0, "Failed to serialize LLM request payload", ex);
    }
  }

  private LlmRawResponse parseCompletionResponse(
      String responseBody, HttpHeaders headers, int latencyMs) {
    if (responseBody == null || responseBody.isBlank()) {
      throw new LlmProviderException(
          provider, model, 200, latencyMs, "LLM provider returned an empty HTTP body");
    }

    JsonNode root;
    try {
      root = objectMapper.readTree(responseBody);
    } catch (IOException ex) {
      throw new LlmProviderException(
          provider, model, 200, latencyMs, "LLM provider returned malformed outer JSON", ex);
    }

    String resolvedModel = textOrDefault(root.get("model"), model);
    String providerRequestId = extractProviderRequestId(root, headers);
    String rawContent = extractAssistantContent(root);

    JsonNode usage = root.path("usage");
    int promptTokens = Math.max(usage.path("prompt_tokens").asInt(0), 0);
    int completionTokens = Math.max(usage.path("completion_tokens").asInt(0), 0);
    BigDecimal costUsd =
        LlmCostCalculator.calculateCostUsd(resolvedModel, promptTokens, completionTokens);

    return LlmRawResponse.builder()
        .provider(provider)
        .model(resolvedModel)
        .providerRequestId(providerRequestId)
        .rawContent(rawContent)
        .promptTokens(promptTokens)
        .completionTokens(completionTokens)
        .latencyMs(latencyMs)
        .costUsd(costUsd)
        .build();
  }

  private static String extractProviderRequestId(JsonNode root, HttpHeaders headers) {
    if (headers != null) {
      String headerRequestId = headers.firstValue("x-request-id").orElse("").trim();
      if (!headerRequestId.isEmpty()) {
        return headerRequestId;
      }
    }

    String groqId = textOrDefault(root.path("x_groq").get("id"), "");
    if (!groqId.isEmpty()) {
      return groqId;
    }

    String completionId = textOrDefault(root.get("id"), "");
    return completionId.isEmpty() ? null : completionId;
  }

  private static String extractAssistantContent(JsonNode root) {
    JsonNode choices = root.get("choices");
    if (choices == null || !choices.isArray() || choices.isEmpty()) {
      return "";
    }
    JsonNode contentNode = choices.get(0).path("message").get("content");
    if (contentNode == null || contentNode.isNull()) {
      return "";
    }
    return contentNode.asText("");
  }

  private static String textOrDefault(JsonNode node, String fallback) {
    if (node == null || node.isNull() || !node.isTextual()) {
      return fallback;
    }
    String trimmed = node.asText().trim();
    return trimmed.isEmpty() ? fallback : trimmed;
  }

  private static int elapsedMillis(long startNanos) {
    return (int) Duration.ofNanos(Math.max(System.nanoTime() - startNanos, 0L)).toMillis();
  }

  URI resolvedEndpointUri() {
    return endpointUri;
  }

  private static URI resolveEndpointUri(URI explicitUri, String baseUrl, String providerName) {
    if (explicitUri != null) {
      return explicitUri;
    }
    if (baseUrl != null && !baseUrl.isBlank()) {
      String trimmed = baseUrl.trim();
      while (trimmed.endsWith("/")) {
        trimmed = trimmed.substring(0, trimmed.length() - 1);
      }
      if (trimmed.endsWith("/chat/completions")) {
        return URI.create(trimmed);
      }
      return URI.create(trimmed + "/chat/completions");
    }
    return resolveDefaultEndpointUri(providerName);
  }

  private static HttpClient buildDefaultHttpClient(
      Duration connectTimeout, URI targetUri, Map<String, String> env) {
    HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(connectTimeout);
    InetSocketAddress proxyAddress = resolveProxyAddress(targetUri, env);
    if (proxyAddress != null) {
      builder.proxy(ProxySelector.of(proxyAddress));
    }
    return builder.build();
  }

  static InetSocketAddress resolveProxyAddress(URI targetUri, Map<String, String> env) {
    if (targetUri == null || env == null || env.isEmpty()) {
      return null;
    }
    String targetHost = targetUri.getHost();
    if (targetHost == null
        || "localhost".equalsIgnoreCase(targetHost)
        || "127.0.0.1".equals(targetHost)
        || "::1".equals(targetHost)
        || "[::1]".equals(targetHost)) {
      return null;
    }
    boolean isHttps = "https".equalsIgnoreCase(targetUri.getScheme());
    String rawProxy =
        isHttps
            ? firstNonBlank(
                env.get("HTTPS_PROXY"),
                env.get("https_proxy"),
                env.get("HTTP_PROXY"),
                env.get("http_proxy"))
            : firstNonBlank(env.get("HTTP_PROXY"), env.get("http_proxy"));
    if (rawProxy == null) {
      return null;
    }
    String candidate = rawProxy.contains("://") ? rawProxy : "http://" + rawProxy;
    try {
      URI proxyUri = URI.create(candidate);
      String proxyHost = proxyUri.getHost();
      int proxyPort = proxyUri.getPort();
      if (proxyHost == null || proxyHost.isBlank()) {
        return null;
      }
      if (proxyPort <= 0) {
        proxyPort = "https".equalsIgnoreCase(proxyUri.getScheme()) ? 443 : 8080;
      }
      return new InetSocketAddress(proxyHost, proxyPort);
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  private static String firstNonBlank(String... values) {
    for (String v : values) {
      if (v != null && !v.isBlank()) {
        return v.trim();
      }
    }
    return null;
  }

  private static URI resolveDefaultEndpointUri(String providerName) {
    if ("openai".equalsIgnoreCase(providerName)) {
      return OPENAI_CHAT_COMPLETIONS_URI;
    }
    return GROQ_CHAT_COMPLETIONS_URI;
  }
}

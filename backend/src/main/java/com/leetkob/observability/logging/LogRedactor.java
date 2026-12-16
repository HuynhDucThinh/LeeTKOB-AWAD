package com.leetkob.observability.logging;

import java.util.regex.Pattern;

/**
 * Redacts secrets (API keys, JWT/auth secrets, bearer tokens, cookies) and student PII / raw
 * prompts from log messages and stack traces before serialization.
 */
public final class LogRedactor {

  public static final String REDACTED_API_KEY = "[REDACTED_API_KEY]";
  public static final String REDACTED_TOKEN = "[REDACTED_TOKEN]";
  public static final String REDACTED_SECRET = "[REDACTED_SECRET]";
  public static final String REDACTED_EMAIL = "[REDACTED_EMAIL]";
  public static final String REDACTED_STUDENT_ID = "[REDACTED_STUDENT_ID]";
  public static final String REDACTED_PII = "[REDACTED_PII]";
  public static final String REDACTED_PROMPT = "[REDACTED_PROMPT]";

  private static final Pattern GROQ_KEY_PATTERN = Pattern.compile("\\bgsk_[A-Za-z0-9_-]{8,}\\b");
  private static final Pattern OPENAI_KEY_PATTERN = Pattern.compile("\\bsk-[A-Za-z0-9_-]{8,}\\b");
  private static final Pattern GITHUB_TOKEN_PATTERN =
      Pattern.compile("\\b(?:gh[pousr]_[A-Za-z0-9_]{12,}|github_pat_[A-Za-z0-9_]{12,})\\b");
  private static final Pattern GOOGLE_KEY_PATTERN =
      Pattern.compile("\\bAIza[0-9A-Za-z\\-_]{20,}\\b");
  private static final Pattern AUTHORIZATION_HEADER_PATTERN =
      Pattern.compile(
          "(?i)(authorization\\s*[:=]\\s*(?:bearer\\s+)?)(?:\"[^\"]+\"|'[^']+'|[^\\s,;}\"']+)");
  private static final Pattern BEARER_TOKEN_PATTERN =
      Pattern.compile("(?i)(\\bbearer\\s+)[A-Za-z0-9._~+/=-]{8,}");
  private static final Pattern ENV_SECRET_KV_PATTERN =
      Pattern.compile(
          "(?i)(\\b(?:MODEL_API_KEY|JWT_SECRET|DEMO_AUTH_TOKEN|DB_PASSWORD|API_KEY|ACCESS_TOKEN|REFRESH_TOKEN|SECRET_KEY)\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[^\\s,;}\"']+)");
  private static final Pattern JWT_COOKIE_PATTERN =
      Pattern.compile("(?i)(\\b(?:jwt|token|session_id)\\s*=\\s*)[^\\s;,}\"']+");
  private static final Pattern RAW_PROMPT_KV_PATTERN =
      Pattern.compile(
          "(?i)(\\b(?:sanitizedPrompt|rawPrompt|systemPrompt|userPrompt|promptPayload|prompt)\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|.+?)(?=(?:,\\s*[a-zA-Z_][a-zA-Z0-9_]*\\s*[:=]|\\r?\\n|$))");
  private static final Pattern PII_KV_PATTERN =
      Pattern.compile(
          "(?i)(\\b(?:studentName|student_name|fullName|full_name|studentCode|student_code|mssv)\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[^,;}\\]\\r\\n]+)");
  private static final Pattern EMAIL_PATTERN =
      Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
  private static final Pattern STUDENT_ID_PATTERN =
      Pattern.compile("(?<![A-Za-z0-9_-])(?:1[89]|2[0-9])\\d{6}(?![A-Za-z0-9_-])");

  private LogRedactor() {}

  /**
   * Redacts secrets, raw prompts, and student PII from arbitrary log text.
   *
   * @param input raw log message or exception text
   * @return sanitized text safe for structured log output
   */
  public static String redact(String input) {
    if (input == null || input.isEmpty()) {
      return input;
    }

    String result = input;
    result = GROQ_KEY_PATTERN.matcher(result).replaceAll(REDACTED_API_KEY);
    result = OPENAI_KEY_PATTERN.matcher(result).replaceAll(REDACTED_API_KEY);
    result = GITHUB_TOKEN_PATTERN.matcher(result).replaceAll(REDACTED_TOKEN);
    result = GOOGLE_KEY_PATTERN.matcher(result).replaceAll(REDACTED_API_KEY);
    result = AUTHORIZATION_HEADER_PATTERN.matcher(result).replaceAll("$1" + REDACTED_TOKEN);
    result = BEARER_TOKEN_PATTERN.matcher(result).replaceAll("$1" + REDACTED_TOKEN);
    result = ENV_SECRET_KV_PATTERN.matcher(result).replaceAll("$1" + REDACTED_SECRET);
    result = JWT_COOKIE_PATTERN.matcher(result).replaceAll("$1" + REDACTED_TOKEN);
    result = RAW_PROMPT_KV_PATTERN.matcher(result).replaceAll("$1" + REDACTED_PROMPT);
    result = PII_KV_PATTERN.matcher(result).replaceAll("$1" + REDACTED_PII);
    result = EMAIL_PATTERN.matcher(result).replaceAll(REDACTED_EMAIL);
    result = STUDENT_ID_PATTERN.matcher(result).replaceAll(REDACTED_STUDENT_ID);
    return result;
  }
}

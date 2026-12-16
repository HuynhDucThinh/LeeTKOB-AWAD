package com.leetkob.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.leetkob.checker.ConstraintCheckPipeline;
import com.leetkob.checker.DefaultConstraintCheckPipeline;
import com.leetkob.checker.llm.GroqLlmClient;
import com.leetkob.checker.llm.LlmClient;
import com.leetkob.domain.ReviewQueueSampler;
import com.leetkob.observability.tracing.LeetKobTracer;
import com.leetkob.security.jwt.JwtUtil;
import com.leetkob.security.publish.AuthResolver;
import com.leetkob.security.publish.DemoAuthAdapter;
import com.leetkob.security.publish.Principal;
import java.time.Clock;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfig {

  @Bean
  @ConditionalOnMissingBean(Clock.class)
  public Clock systemClock() {
    return Clock.systemUTC();
  }

  @Bean
  @ConditionalOnMissingBean(ReviewQueueSampler.class)
  public ReviewQueueSampler reviewQueueSampler() {
    return new ReviewQueueSampler();
  }

  public LlmClient llmClient(
      String role,
      String modelOffRaw,
      String modelProvider,
      String modelName,
      String modelApiKey,
      ObjectMapper objectMapper) {
    return llmClient(role, modelOffRaw, modelProvider, modelName, modelApiKey, "", objectMapper);
  }

  @Bean
  @ConditionalOnMissingBean(LlmClient.class)
  public LlmClient llmClient(
      @Value("${leetkob.role:all}") String role,
      @Value("${leetkob.checker.model-off:${MODEL_OFF:false}}") String modelOffRaw,
      @Value("${leetkob.checker.model-provider:${MODEL_PROVIDER:groq}}") String modelProvider,
      @Value("${leetkob.checker.model-name:${MODEL_NAME:openai/gpt-oss-120b}}") String modelName,
      @Value("${leetkob.checker.model-api-key:${MODEL_API_KEY:}}") String modelApiKey,
      @Value("${leetkob.checker.model-base-url:${MODEL_BASE_URL:}}") String modelBaseUrl,
      ObjectMapper objectMapper) {
    boolean workerExecutesChecker = "worker".equalsIgnoreCase(role) || "all".equalsIgnoreCase(role);
    boolean modelOff = isModelOffEnabled(modelOffRaw);
    if (workerExecutesChecker && !modelOff && (modelApiKey == null || modelApiKey.isBlank())) {
      throw new IllegalStateException(
          "MODEL_API_KEY must be configured when LEETKOB_ROLE=" + role + " and MODEL_OFF is false");
    }
    return GroqLlmClient.builder()
        .provider(modelProvider)
        .model(modelName)
        .apiKey(modelApiKey)
        .baseUrl(modelBaseUrl)
        .objectMapper(objectMapper)
        .build();
  }

  @Bean
  @ConditionalOnMissingBean(ConstraintCheckPipeline.class)
  public ConstraintCheckPipeline constraintCheckPipeline(
      LlmClient llmClient, ObjectProvider<LeetKobTracer> tracerProvider) {
    LeetKobTracer tracer = tracerProvider.getIfAvailable(LeetKobTracer::noop);
    return DefaultConstraintCheckPipeline.builder().llmClient(llmClient).tracer(tracer).build();
  }

  private static boolean isModelOffEnabled(String modelOffRaw) {
    if (modelOffRaw == null) {
      return false;
    }
    String normalized = modelOffRaw.trim();
    return "1".equals(normalized) || "true".equalsIgnoreCase(normalized);
  }

  @Bean
  @ConditionalOnMissingBean(ObjectMapper.class)
  public ObjectMapper objectMapper() {
    ObjectMapper mapper = new ObjectMapper();
    mapper.registerModule(new JavaTimeModule());
    mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    return mapper;
  }

  /**
   * Fail-closed authentication (AI-LOG A09). There is no fallback identity table in production
   * code: a missing or weak {@code DEMO_AUTH_TOKEN} stops startup. When {@link JwtUtil} is present
   * in the application context, valid signed JWT Bearer tokens are also resolved to their real user
   * email and role. Test identities live only in {@code src/test}, where contract tests register
   * their own {@code @Primary} resolver.
   */
  @Bean
  @ConditionalOnMissingBean(AuthResolver.class)
  public AuthResolver defaultAuthResolver(
      @Value("${DEMO_AUTH_TOKEN:}") String demoToken, ObjectProvider<JwtUtil> jwtUtilProvider) {
    AuthResolver demoResolver = DemoAuthAdapter.fromToken(demoToken);
    JwtUtil jwtUtil = jwtUtilProvider.getIfAvailable();
    if (jwtUtil == null) {
      return demoResolver;
    }
    return authorizationHeader -> {
      Optional<Principal> demoPrincipal = demoResolver.authenticate(authorizationHeader);
      if (demoPrincipal.isPresent()) {
        return demoPrincipal;
      }
      if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
        return Optional.empty();
      }
      String token = authorizationHeader.substring("Bearer ".length()).trim();
      if (token.isEmpty() || !jwtUtil.validateToken(token)) {
        return Optional.empty();
      }
      String email = jwtUtil.getEmailFromToken(token);
      String role = jwtUtil.getRoleFromToken(token);
      if (email == null || email.isBlank()) {
        return Optional.empty();
      }
      return Optional.of(new Principal(email, role));
    };
  }
}

package com.leetkob.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leetkob.LeetKobApplication;
import com.leetkob.entity.User;
import com.leetkob.repository.ClassMembershipRepository;
import com.leetkob.repository.UserRepository;
import com.leetkob.security.jwt.JwtUtil;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(
    classes = LeetKobApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AppealHistoryAndEvidenceIntegrationTest {

  private static final String PAST_DEADLINE = "2020-01-01T00:00:00.000Z";

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  @Autowired private UserRepository userRepository;

  @Autowired private ClassMembershipRepository classMembershipRepository;

  @Autowired private PasswordEncoder passwordEncoder;

  @Autowired private JwtUtil jwtUtil;

  @Autowired private ObjectMapper objectMapper;

  private HttpClient httpClient;

  private User adminUser;
  private User ta1User;
  private User ta2User;
  private User student1User;
  private User student2User;

  private String adminToken;
  private String ta1Token;
  private String ta2Token;
  private String student1Token;
  private String student2Token;

  private int labId;
  private int submission1Id;
  private int submission2Id;

  @BeforeEach
  void resetDatabase() {
    httpClient = HttpClient.newHttpClient();

    jdbcTemplate.update("DELETE FROM appeal_decisions");
    jdbcTemplate.update("DELETE FROM appeals");
    jdbcTemplate.update("DELETE FROM llm_call_logs");
    jdbcTemplate.update("DELETE FROM judge_jobs");
    jdbcTemplate.update("DELETE FROM submissions");
    jdbcTemplate.update("DELETE FROM publication_audit");
    jdbcTemplate.update("DELETE FROM published_marks");
    jdbcTemplate.update("DELETE FROM publications");
    jdbcTemplate.update("DELETE FROM review_items");
    jdbcTemplate.update("DELETE FROM counted_submissions");
    jdbcTemplate.update("DELETE FROM lab_constraints");
    jdbcTemplate.update("DELETE FROM lab_tests");
    jdbcTemplate.update("DELETE FROM ta_classes");
    jdbcTemplate.update("DELETE FROM labs");
    jdbcTemplate.update("DELETE FROM class_members");
    jdbcTemplate.update("DELETE FROM classes");
    jdbcTemplate.update("DELETE FROM oauth_accounts");
    jdbcTemplate.update("DELETE FROM users");

    classMembershipRepository.ensureClass(10, "CSC13114-A", "Intro to C++ — Class 10");
    classMembershipRepository.ensureClass(20, "CSC13114-B", "Intro to C++ — Class 20");

    adminUser = createUser("admin@leetkob.edu", "System Admin", "admin");
    ta1User = createUser("ta1@leetkob.edu", "TA Class 10", "ta");
    ta2User = createUser("ta2@leetkob.edu", "TA Class 20", "ta");
    student1User = createUser("student1@leetkob.edu", "Student 1", "student");
    student2User = createUser("student2@leetkob.edu", "Student 2", "student");

    classMembershipRepository.ensureMember(10, ta1User.getId(), "ta");
    classMembershipRepository.ensureMember(20, ta2User.getId(), "ta");
    classMembershipRepository.ensureMember(10, student1User.getId(), "student");
    classMembershipRepository.ensureMember(10, student2User.getId(), "student");

    classMembershipRepository.ensureTaClass(ta1User.getEmail(), 10);
    classMembershipRepository.ensureTaClass(ta2User.getEmail(), 20);

    adminToken = jwtUtil.generateToken(adminUser.getId(), adminUser.getEmail(), "admin");
    ta1Token = jwtUtil.generateToken(ta1User.getId(), ta1User.getEmail(), "ta");
    ta2Token = jwtUtil.generateToken(ta2User.getId(), ta2User.getEmail(), "ta");
    student1Token = jwtUtil.generateToken(student1User.getId(), student1User.getEmail(), "student");
    student2Token = jwtUtil.generateToken(student2User.getId(), student2User.getEmail(), "student");

    labId = 100;
    jdbcTemplate.update(
        "INSERT INTO labs (id, class_id, deadline, title, statement_md, cost_cap_usd) "
            + "VALUES (?, 10, ?, 'Merge Sort', '# Sort without std::sort', 5.0)",
        labId,
        PAST_DEADLINE);

    jdbcTemplate.update(
        "INSERT INTO lab_constraints (lab_id, constraint_id, constraint_type, description, deduction_tenths) "
            + "VALUES (?, 'C1', 'hard', 'Do not use std::sort', 30), "
            + "(?, 'C2', 'semantic', 'Must use divide and conquer merge sort', 20)",
        labId,
        labId);

    submission1Id = 1001;
    submission2Id = 1002;
    jdbcTemplate.update(
        "INSERT INTO submissions (id, lab_id, student_id, source_code, stripped_code, judge_status, score_tenths, passed_tests, total_tests, trace_id) "
            + "VALUES (?, ?, ?, 'int main(){ std::sort(a,a+n); }', 'int main(){ std::sort(a,a+n); }', 'AC', 100, 5, 5, 'tr-1001'), "
            + "(?, ?, ?, 'int main(){ mergeSort(a,0,n); }', 'int main(){ mergeSort(a,0,n); }', 'AC', 100, 5, 5, 'tr-1002')",
        submission1Id,
        labId,
        student1User.getId(),
        submission2Id,
        labId,
        student2User.getId());

    jdbcTemplate.update(
        "INSERT INTO counted_submissions (id, lab_id, student_id, judge_status, score_tenths) "
            + "VALUES (?, ?, ?, 'AC', 70), (?, ?, ?, 'AC', 100)",
        submission1Id,
        labId,
        student1User.getId().toString(),
        submission2Id,
        labId,
        student2User.getId().toString());
  }

  private User createUser(String email, String fullName, String role) {
    return userRepository.saveAndFlush(
        User.builder()
            .email(email)
            .fullName(fullName)
            .role(role)
            .passwordHash(passwordEncoder.encode("Password@123"))
            .build());
  }

  private HttpResponse<String> send(String method, String path, String bearerToken, String body)
      throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder().uri(URI.create("http://127.0.0.1:" + port + path));
    if (bearerToken != null) {
      builder.header("Authorization", "Bearer " + bearerToken);
    }
    if (body != null) {
      builder.header("Content-Type", "application/json");
      builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
    } else {
      builder.method(method, HttpRequest.BodyPublishers.noBody());
    }
    return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private void assertProblem(
      HttpResponse<String> response, int expectedStatus, String expectedSlug, String expectedPath)
      throws Exception {
    assertEquals(expectedStatus, response.statusCode());
    assertTrue(
        response
            .headers()
            .firstValue("Content-Type")
            .orElse("")
            .startsWith("application/problem+json"));
    assertEquals("no-store", response.headers().firstValue("Cache-Control").orElse(""));
    assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElse(""));

    JsonNode node = objectMapper.readTree(response.body());
    assertEquals("https://leetkob.example/problems/" + expectedSlug, node.get("type").asText());
    assertEquals(expectedStatus, node.get("status").asInt());
    assertFalse(node.get("title").asText().isBlank());
    assertFalse(node.get("detail").asText().isBlank());
    if (expectedPath != null) {
      assertEquals(expectedPath, node.get("instance").asText());
    }
  }

  private void insertItem(int submissionId, String constraintId, String verdict, String decision) {
    jdbcTemplate.update(
        "INSERT INTO review_items (submission_id, constraint_id, verdict, source, evidence_json, in_queue, sampled_pass, decision) "
            + "VALUES (?, ?, ?, 'llm', '[]', TRUE, FALSE, ?)",
        submissionId,
        constraintId,
        verdict,
        decision);
  }

  private void publish() throws Exception {
    assertEquals(200, send("POST", "/v1/labs/" + labId + "/publish", ta1Token, "{}").statusCode());
  }

  private HttpResponse<String> appeal(String constraintId) throws Exception {
    return send(
        "POST",
        "/v1/submissions/" + submission1Id + "/appeals",
        student1Token,
        "{\"constraintId\":\"" + constraintId + "\",\"reason\":\"I disagree\"}");
  }

  private JsonNode decideAppeal(long appealId, String status, String reason) throws Exception {
    HttpResponse<String> response =
        send(
            "PUT",
            "/v1/appeals/" + appealId + "/decision",
            ta1Token,
            "{\"status\":\"" + status + "\",\"decisionReason\":\"" + reason + "\"}");
    assertEquals(200, response.statusCode());
    return objectMapper.readTree(response.body());
  }

  private int publishedScore() {
    return jdbcTemplate.queryForObject(
        "SELECT score_tenths FROM published_marks WHERE submission_id = ?",
        Integer.class,
        submission1Id);
  }

  private long countAppeals() {
    return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM appeals", Long.class);
  }

  @Test
  void everyAppealDecisionIsKeptAndReversedDecisionsNeverAddPointsTwice() throws Exception {
    insertItem(submission1Id, "C1", "violation", "violation");
    publish();
    long appealId = objectMapper.readTree(appeal("C1").body()).get("id").asLong();

    decideAppeal(appealId, "rejected", "Line 1 calls std::sort");
    assertEquals(70, publishedScore());
    decideAppeal(appealId, "accepted", "Checked again");
    assertEquals(100, publishedScore());
    decideAppeal(appealId, "accepted", "Checked again");
    decideAppeal(appealId, "rejected", "Accepted by mistake");
    assertEquals(70, publishedScore());
    decideAppeal(appealId, "accepted", "Final answer");
    assertEquals(100, publishedScore());

    JsonNode history =
        objectMapper
            .readTree(send("GET", "/v1/labs/" + labId + "/appeals", student1Token, null).body())
            .get(0)
            .get("history");
    // The exact repeat is not a new decision, so 5 requests leave 4 entries.
    assertEquals(4, history.size());
    assertEquals("rejected", history.get(0).get("status").asText());
    assertEquals("Line 1 calls std::sort", history.get(0).get("reason").asText());
    assertEquals("ta1@leetkob.edu", history.get(0).get("decidedBy").asText());
    assertNotNull(Instant.parse(history.get(0).get("decidedAt").asText()));
    assertEquals(70, history.get(1).get("scoreBeforeTenths").asInt());
    assertEquals(100, history.get(1).get("scoreAfterTenths").asInt());
  }

  @Test
  void acceptedAppealOnMarkFlooredAtZeroIsRecomputedFromRemainingDeductions() throws Exception {
    jdbcTemplate.update("UPDATE lab_constraints SET deduction_tenths = 60 WHERE lab_id = ?", labId);
    jdbcTemplate.update(
        "UPDATE counted_submissions SET score_tenths = 0 WHERE id = ?", submission1Id);
    insertItem(submission1Id, "C1", "violation", "violation");
    insertItem(submission1Id, "C2", "violation", "violation");
    publish();
    assertEquals(0, publishedScore());

    long appealId = objectMapper.readTree(appeal("C1").body()).get("id").asLong();
    decideAppeal(appealId, "accepted", "C1 does not apply");

    // 100 - 60 (C2 still stands) = 40, not 0 + 60.
    assertEquals(40, publishedScore());
  }

  @Test
  void appealIsRefusedForNonDeductionsAndAfterSevenDays() throws Exception {
    insertItem(submission1Id, "C1", "violation", "violation");
    insertItem(submission1Id, "C2", "pass", "pass");
    publish();
    String path = "/v1/submissions/" + submission1Id + "/appeals";

    assertProblem(appeal("C2"), 400, "validation", path);
    assertProblem(appeal("NOPE"), 400, "validation", path);

    String receipt = jdbcTemplate.queryForObject("SELECT receipt FROM publications", String.class);
    String publishedAt = objectMapper.readTree(receipt).get("publishedAt").asText();
    jdbcTemplate.update(
        "UPDATE publications SET receipt = ?",
        receipt.replace(publishedAt, Instant.now().minus(Duration.ofDays(8)).toString()));
    assertProblem(appeal("C1"), 409, "appeal-window-closed", path);
    assertEquals(0, countAppeals());

    jdbcTemplate.update(
        "UPDATE publications SET receipt = ?",
        receipt.replace(publishedAt, Instant.now().minus(Duration.ofDays(6)).toString()));
    assertEquals(201, appeal("C1").statusCode());
  }

  @Test
  void violationNeedsEvidenceWhichTheStudentSeesOnlyAfterPublish() throws Exception {
    insertItem(submission1Id, "C2", "unsure", null);
    String path = "/v1/labs/" + labId + "/review-queue/" + submission1Id + "/C2";

    assertProblem(
        send("PUT", path, ta1Token, "{\"decision\":\"violation\"}"), 400, "validation", path);
    assertProblem(
        send("PUT", path, ta1Token, "{\"decision\":\"violation\",\"evidenceLines\":[2]}"),
        400,
        "validation",
        path);
    assertEquals(
        200,
        send(
                "PUT",
                path,
                ta1Token,
                "{\"decision\":\"violation\",\"evidenceLines\":[1,1],\"note\":\"No merge step\"}")
            .statusCode());

    JsonNode before =
        objectMapper.readTree(
            send("GET", "/v1/submissions/" + submission1Id, student1Token, null).body());
    assertTrue(before.path("publishedDeductions").isNull());
    assertFalse(before.toString().contains("No merge step"));

    publish();
    JsonNode deduction =
        objectMapper
            .readTree(send("GET", "/v1/submissions/" + submission1Id, student1Token, null).body())
            .get("publishedDeductions")
            .get(0);
    assertEquals("No merge step", deduction.get("reason").asText());
    assertEquals(1, deduction.get("evidence").size());
    assertEquals(1, deduction.get("evidence").get(0).get("line").asInt());
    assertEquals(
        "int main(){ std::sort(a,a+n); }", deduction.get("evidence").get(0).get("text").asText());

    // Decisions are final after publish; changes go through appeals (FAQ-12).
    assertProblem(
        send("PUT", path, ta1Token, "{\"decision\":\"pass\"}"), 409, "lab-already-published", path);
    assertEquals(80, publishedScore());
  }
}

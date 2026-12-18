package com.isslab.se_form_backend.account;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.isslab.se_form_backend.persistence.repository.*;
import com.isslab.se_form_backend.security.JwtUtil;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real security, HTTP handlers, services and PostgreSQL; never loads private configuration. */
@SpringBootTest(properties={
 "spring.config.location=classpath:/application-example.yaml",
 "spring.jpa.show-sql=false", "spring.sql.init.mode=never", "spring.jpa.hibernate.ddl-auto=validate",
 "admin.username=ta-admin", "admin.password=t04-admin-only",
 "jwt.secretKey=t04-integration-key-only-at-least-32-bytes"
})
@AutoConfigureMockMvc
class AccountApiIT {
 @DynamicPropertySource static void database(DynamicPropertyRegistry properties) throws Exception {
  String url=required("test.database.url"),user=required("test.database.username"),password=required("test.database.password");
  // Separate schema from PersistenceSchemaIT, in the explicitly supplied disposable database.
  try(var connection=DriverManager.getConnection(url,user,password); var statement=connection.createStatement()) {
   statement.execute("CREATE SCHEMA t04_accounts"); connection.setSchema("t04_accounts");
   statement.execute(new ClassPathResource("db/schema-v1.sql").getContentAsString(StandardCharsets.UTF_8));
  }
  String accountUrl=url+(url.contains("?")?"&":"?")+"currentSchema=t04_accounts";
  properties.add("spring.datasource.url",()->accountUrl); properties.add("spring.datasource.username",()->user); properties.add("spring.datasource.password",()->password);
 }
 private static String required(String name) { String value=System.getProperty(name); if(value==null||value.isBlank()) throw new IllegalStateException("Supply isolated test property "+name); return value; }
 @Autowired MockMvc mvc; @Autowired ObjectMapper mapper; @Autowired StudentRepository students;
 @Autowired ReviewerRepository reviewers; @Autowired PasswordEncoder encoder; @Autowired JwtUtil jwt; @Autowired JdbcTemplate jdbc;
 String admin;
 @BeforeEach void cleanFixtures() throws Exception {
  assertThat(jdbc.queryForObject("select current_schema()",String.class)).isEqualTo("t04_accounts");
  jdbc.execute("TRUNCATE form_submission,reviewer_grade,presenter_grade,absence,presenter,reviewer,student");
  admin=login("ta-admin","t04-admin-only");
 }
 String login(String id,String password) throws Exception {
  var result=mvc.perform(post("/api/auth/login").contentType("application/json").content(mapper.writeValueAsString(java.util.Map.of("username",id,"password",password))))
    .andExpect(status().isOk()).andReturn();
  return mapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
 }
 ResultActions create(String id,boolean daytime) throws Exception {
  return mvc.perform(post("/api/students").header("Authorization","Bearer "+admin).contentType("application/json")
   .content(mapper.writeValueAsString(java.util.Map.of("studentId",id,"name","王同學","classType",daytime,"email",id+"@example.edu"))));
 }
 ResultActions upload(String body) throws Exception {
  return mvc.perform(multipart("/api/students/import").file(new MockMultipartFile("file","roster.csv","text/csv",body.getBytes(StandardCharsets.UTF_8))).header("Authorization","Bearer "+admin));
 }
 ResultActions change(String token,String old,String next) throws Exception {
  return mvc.perform(post("/api/password/change").header("Authorization","Bearer "+token).contentType("application/json")
    .content(mapper.writeValueAsString(java.util.Map.of("oldPassword",old,"newPassword",next))));
 }
 @Test void adminIdentityNeedsNoStudentAndUsesConfiguredUsername() throws Exception {
  assertThat(students.count()).isZero();
  mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+admin)).andExpect(status().isOk())
    .andExpect(jsonPath("$.username").value("ta-admin")).andExpect(jsonPath("$.roles").value(org.hamcrest.Matchers.hasItem("ADMIN")))
    .andExpect(content().json("{\"studentId\":null,\"name\":null,\"classType\":null,\"isQualified\":null}"));
 }
 @Test void initializesOnlyDaytimeReviewersWithSaltedDefaultAndPublicProfile() throws Exception {
  create("0001",true).andExpect(status().isCreated()).andExpect(jsonPath("$.studentId").value("0001"))
    .andExpect(jsonPath("$.classType").value(true)).andExpect(jsonPath("$.passwordHashed").doesNotExist());
  create("0002",false).andExpect(status().isCreated()); create("0003",true).andExpect(status().isCreated());
  assertThat(reviewers.count()).isEqualTo(2); assertThat(reviewers.existsById("0002")).isFalse();
  var hash=reviewers.findById("0001").orElseThrow().getPasswordHashed();
  assertThat(encoder.matches("000000",hash)).isTrue();
  assertThat(hash).isNotEqualTo(reviewers.findById("0003").orElseThrow().getPasswordHashed());
  mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+login("0001","000000"))).andExpect(status().isOk())
    .andExpect(jsonPath("$.roles[0]").value("PASSWORD_CHANGE_REQUIRED"))
    .andExpect(jsonPath("$.mustChangePassword").value(true)).andExpect(jsonPath("$.isQualified").value(true));
  mvc.perform(post("/api/auth/login").contentType("application/json").content("{\"username\":\"0002\",\"password\":\"000000\"}"))
    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
 }
 @Test void disqualifiedReviewerCanLoginReadAccountAndChangePassword() throws Exception {
  create("r1",true).andExpect(status().isCreated());
  var reviewer=reviewers.findById("r1").orElseThrow(); reviewer.setIsQualified(false); reviewers.saveAndFlush(reviewer);
  String token=login("r1","000000");
  mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.isQualified").value(false));
  change(token,"000000","new-pass").andExpect(status().isNoContent());
  assertThat(reviewers.findById("r1").orElseThrow().getIsQualified()).isFalse();
  login("r1","new-pass");
 }
 @Test void passwordFailureAndResetPreserveQualificationAndProfile() throws Exception {
  create("r1",true).andExpect(status().isCreated()); var r=reviewers.findById("r1").orElseThrow();r.setIsQualified(false);reviewers.saveAndFlush(r);
  String token=login("r1","000000"),hash=r.getPasswordHashed();
  change(token,"wrong","new-pass").andExpect(status().isUnauthorized());
  assertThat(reviewers.findById("r1").orElseThrow().getPasswordHashed()).isEqualTo(hash);
  change(token,"000000","short").andExpect(status().isBadRequest());
  change(token,"000000","000000").andExpect(status().isBadRequest());
  change(token,"000000","密".repeat(25)).andExpect(status().isBadRequest());
  change(token,"000000","new-pass").andExpect(status().isNoContent());
  mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
  String activated = login("r1", "new-pass");
  mvc.perform(post("/api/password/reset").header("Authorization","Bearer "+admin).contentType("application/json")
    .content("{\"studentId\":\"r1\",\"temporaryPassword\":\"000000\"}")).andExpect(status().isBadRequest());
  mvc.perform(post("/api/password/reset").header("Authorization","Bearer "+admin).contentType("application/json")
    .content("{\"studentId\":\"r1\",\"temporaryPassword\":\"ta-issued-temporary\"}"))
    .andExpect(status().isNoContent());
  mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+activated)).andExpect(status().isUnauthorized());
  mvc.perform(post("/api/auth/login").contentType("application/json")
    .content("{\"username\":\"r1\",\"password\":\"new-pass\"}")).andExpect(status().isUnauthorized());
  String reset = login("r1", "ta-issued-temporary");
  mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+reset))
    .andExpect(status().isOk()).andExpect(jsonPath("$.mustChangePassword").value(true));
  change(reset, "ta-issued-temporary", "reviewer-chosen").andExpect(status().isNoContent());
  login("r1", "reviewer-chosen");
  assertThat(reviewers.findById("r1").orElseThrow().getIsQualified()).isFalse();
  assertThat(students.findById("r1").orElseThrow().getName()).isEqualTo("王同學");
 }
 @Test void rejectsUnauthenticatedAndUnauthorizedAccessWithEnvelope() throws Exception {
  mvc.perform(get("/api/students")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
  mvc.perform(get("/api/auth/me").header("Authorization","Bearer invalid")).andExpect(status().isUnauthorized());
  create("r1",true).andExpect(status().isCreated()); String token=login("r1","000000");
  mvc.perform(get("/api/students").header("Authorization","Bearer "+token)).andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  mvc.perform(post("/api/password/reset").header("Authorization","Bearer "+token).contentType("application/json").content("{\"studentId\":\"r1\"}")).andExpect(status().isForbidden());
  change(admin,"t04-admin-only","new-pass").andExpect(status().isForbidden());
  mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+jwt.generateToken("missing", java.util.UUID.randomUUID())))
    .andExpect(status().isUnauthorized());
 }
 @Test void importedReviewerMustChangePasswordBeforeVotingOrReadingContext() throws Exception {
  upload("studentId,name,classType,email\nr1,Reviewer,true,r1@example.edu\np1,Presenter,false,p1@example.edu\n")
    .andExpect(status().isCreated());
  jdbc.update("insert into presenter(presenter_id,week,present_order) values ('p1',1,1)");
  String initial = login("r1", "000000");
  mvc.perform(get("/api/weeks/1/context").header("Authorization","Bearer "+initial)).andExpect(status().isForbidden());
  var ballot = "{\"bestPresenterId\":null,\"worstPresenterId\":null,\"comment\":\"attended\"}";
  mvc.perform(put("/api/weeks/1/submission").header("Authorization","Bearer "+initial).contentType("application/json")
    .content(ballot)).andExpect(status().isForbidden());
  change(initial, "000000", "reviewer-chosen").andExpect(status().isNoContent());
  String activated = login("r1", "reviewer-chosen");
  mvc.perform(get("/api/weeks/1/context").header("Authorization","Bearer "+activated))
    .andExpect(status().isOk()).andExpect(jsonPath("$.canSubmit").value(true));
  mvc.perform(put("/api/weeks/1/submission").header("Authorization","Bearer "+activated).contentType("application/json")
    .content(ballot)).andExpect(status().isOk());
 }
 @Test void strictJsonRejectsCoercionUnknownAndReadOnlyFields() throws Exception {
  for(String body:java.util.List.of("{\"studentId\":1,\"name\":\"A\",\"classType\":true,\"email\":\"a\"}",
    "{\"studentId\":\"1\",\"name\":\"A\",\"classType\":\"true\",\"email\":\"a\"}",
    "{\"studentId\":\"1\",\"name\":\"A\",\"classType\":1,\"email\":\"a\"}",
    "{\"studentId\":\"1\",\"name\":null,\"classType\":true,\"email\":\"a\"}",
    "{\"studentId\":\"1\",\"name\":\" \",\"classType\":true,\"email\":\"a\"}",
    "{\"studentId\":\"1\",\"name\":\"A\",\"classType\":true,\"email\":\"a\",\"isQualified\":false}","[]","{")) {
   mvc.perform(post("/api/students").header("Authorization","Bearer "+admin).contentType("application/json").content(body)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
  }
  assertThat(students.count()).isZero();
 }
 @Test void csvCreatesBothRolesPreservesQuotedFieldsAndLeadingZeros() throws Exception {
  upload("\uFEFFstudentId,name,classType,email\n001,\"王,同學\n甲\",true,a@example.edu\n002,乙,false,b@example.edu\n003,丙,true,c@example.edu\n")
   .andExpect(status().isCreated()).andExpect(content().json("{\"studentsCreated\":3,\"reviewersCreated\":2}"));
  assertThat(students.findById("001").orElseThrow().getName()).isEqualTo("王,同學\n甲"); login("001","000000");
  assertThat(reviewers.existsById("002")).isFalse();
 }
 @Test void malformedLateCsvRowWritesNothing() throws Exception {
  upload("studentId,name,classType,email\n001,A,true,a\n002,B,DAY,b\n").andExpect(status().isBadRequest())
    .andExpect(jsonPath("$.error.code").value("INVALID_CSV")).andExpect(jsonPath("$.error.details[0].row").value(3));
  assertThat(students.count()).isZero();assertThat(reviewers.count()).isZero();
 }
 @Test void duplicateCsvIdsRejectWholeImportWithRecordDetails() throws Exception {
  upload("studentId,name,classType,email\n001,A,true,a\n001,B,false,b\n").andExpect(status().isConflict())
    .andExpect(jsonPath("$.error.code").value("DUPLICATE_STUDENT")).andExpect(jsonPath("$.error.details[0].row").value(3));
  assertThat(students.count()).isZero();
 }
 @Test void existingDuplicateDoesNotOverwriteAccountOrEarlierRows() throws Exception {
  create("001",true).andExpect(status().isCreated()); var r=reviewers.findById("001").orElseThrow();r.setIsQualified(false);r.setPasswordHashed(encoder.encode("private-pass"));reviewers.saveAndFlush(r);
  upload("studentId,name,classType,email\n002,B,true,b\n001,Overwrite,false,b\n").andExpect(status().isConflict()).andExpect(jsonPath("$.error.details[0].row").value(3));
  create("001",false).andExpect(status().isConflict());
  assertThat(students.existsById("002")).isFalse();assertThat(students.findById("001").orElseThrow().getName()).isEqualTo("王同學");
  assertThat(reviewers.findById("001").orElseThrow().getIsQualified()).isFalse();login("001","private-pass");
 }
 @Test void databaseFailureMidImportRollsBackStudentsAndReviewers() throws Exception {
  jdbc.execute("CREATE FUNCTION reject_t04_reviewer() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.reviewer_id='fail' THEN RAISE EXCEPTION 'synthetic test failure'; END IF; RETURN NEW; END $$");
  jdbc.execute("CREATE TRIGGER reject_t04 BEFORE INSERT ON reviewer FOR EACH ROW EXECUTE FUNCTION reject_t04_reviewer()");
  try {
   upload("studentId,name,classType,email\n001,A,true,a\nfail,B,true,b\n").andExpect(status().isInternalServerError()).andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
   assertThat(students.count()).isZero();assertThat(reviewers.count()).isZero();
  } finally { jdbc.execute("DROP TRIGGER reject_t04 ON reviewer");jdbc.execute("DROP FUNCTION reject_t04_reviewer()"); }
 }
 @Test void listGetAndPatchExposeOnlyProfileAndPreserveCredentials() throws Exception {
  create("002",false).andExpect(status().isCreated());create("001",true).andExpect(status().isCreated());
  var hash=reviewers.findById("001").orElseThrow().getPasswordHashed();
  mvc.perform(get("/api/students").header("Authorization","Bearer "+admin)).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].studentId").value("001"))
    .andExpect(jsonPath("$.items[0].password").doesNotExist()).andExpect(jsonPath("$.items[0].classSkipped").doesNotExist());
  mvc.perform(patch("/api/students/001").header("Authorization","Bearer "+admin).contentType("application/json").content("{\"name\":\"新名字\"}"))
    .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("新名字")).andExpect(jsonPath("$.email").value("001@example.edu"));
  for(String body:java.util.List.of("{\"name\":null}","{\"classType\":false}","{\"passwordHashed\":\"x\"}","{\"isQualified\":false}"))
   mvc.perform(patch("/api/students/001").header("Authorization","Bearer "+admin).contentType("application/json").content(body)).andExpect(status().isBadRequest());
  assertThat(reviewers.findById("001").orElseThrow().getPasswordHashed()).isEqualTo(hash);
  mvc.perform(get("/api/students/missing").header("Authorization","Bearer "+admin)).andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
 }
 @Test void unreferencedStudentAndReviewerDeleteAtomically() throws Exception {
  create("r1",true).andExpect(status().isCreated());
  mvc.perform(delete("/api/students/r1").header("Authorization","Bearer "+admin)).andExpect(status().isNoContent());
  assertThat(students.count()).isZero();assertThat(reviewers.count()).isZero();
 }
 @Test void referencedStudentDeletionRollsBackReviewerDeletion() throws Exception {
  create("r1",true).andExpect(status().isCreated());
  jdbc.update("insert into absence(student_id,week,leave) values ('r1',1,false)");
  mvc.perform(delete("/api/students/r1").header("Authorization","Bearer "+admin)).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("STUDENT_IN_USE"));
  assertThat(students.existsById("r1")).isTrue();assertThat(reviewers.existsById("r1")).isTrue();login("r1","000000");
 }
 @Test void reviewerGradeReferencePreventsReviewerDeletion() throws Exception {
  create("r1",true).andExpect(status().isCreated());jdbc.update("insert into reviewer_grade(reviewer_id,week,grade) values ('r1',1,0)");
  mvc.perform(delete("/api/students/r1").header("Authorization","Bearer "+admin)).andExpect(status().isConflict());
  assertThat(reviewers.existsById("r1")).isTrue();
 }
 @Test void removedLegacyRoutesHaveNoMutatingHandlers() throws Exception {
  create("r1",true).andExpect(status().isCreated());
  mvc.perform(get("/api/student/eligibility").header("Authorization","Bearer "+admin)).andExpect(status().isNotFound());
  mvc.perform(post("/api/student/batch").header("Authorization","Bearer "+admin).contentType("application/json").content("{}"))
    .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404,405));
  mvc.perform(put("/api/student/").header("Authorization","Bearer "+admin).contentType("application/json").content("{}"))
    .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404,405));
  assertThat(students.existsById("r1")).isTrue();assertThat(reviewers.existsById("r1")).isTrue();
 }
 @Test void missingUploadAndResetTargetReturnClientErrors() throws Exception {
  mvc.perform(multipart("/api/students/import").header("Authorization","Bearer "+admin)).andExpect(status().isBadRequest());
  mvc.perform(post("/api/password/reset").header("Authorization","Bearer "+admin).contentType("application/json")
    .content("{\"studentId\":\"missing\",\"temporaryPassword\":\"test-temporary\"}"))
    .andExpect(status().isNotFound());
 }
}

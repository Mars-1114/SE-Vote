package com.isslab.se_form_backend.account;
import com.isslab.se_form_backend.helper.CsvReader;
import com.isslab.se_form_backend.web.account.AccountProblem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import java.nio.charset.StandardCharsets;
import static org.assertj.core.api.Assertions.*;
class CsvReaderTest {
 private final CsvReader reader=new CsvReader();
 private MockMultipartFile csv(String body) { return new MockMultipartFile("file","roster.csv","text/csv",body.getBytes(StandardCharsets.UTF_8)); }
 @Test void preservesBomUtf8QuotedCommasMultilineAndLeadingZeros() {
  var rows=reader.loadStudentsFromCsv(csv("\uFEFFstudentId,name,classType,email\n0001,\"王,小明\n同學\",true,a@example.edu\n0002,林同學,false,b@example.edu\n"));
  assertThat(rows).hasSize(2); assertThat(rows.getFirst().student().studentId()).isEqualTo("0001");
  assertThat(rows.getFirst().student().name()).isEqualTo("王,小明\n同學");
  assertThat(rows.get(1).student().classType()).isFalse(); assertThat(rows.get(1).row()).isEqualTo(3);
 }
 @ParameterizedTest @ValueSource(strings={"", "name,studentId,classType,email\n", "studentId,name,classType,email,extra\n", "studentId,name,classType,email\n1,A,DAY,a\n", "studentId,name,classType,email\n1,A,TRUE,a\n", "studentId,name,classType,email\n1,A,true\n", "studentId,name,classType,email\n1,,true,a\n", "studentId,name,classType,email\n1,\"broken,true,a\n", "studentId,name,classType,email\n\n"})
 void rejectsMalformedRosters(String body) { assertThatThrownBy(()->reader.loadStudentsFromCsv(csv(body))).isInstanceOfSatisfying(AccountProblem.class,e->assertThat(e.code()).isEqualTo("INVALID_CSV")); }
 @Test void rejectsMalformedUtf8() { assertThatThrownBy(()->reader.loadStudentsFromCsv(new MockMultipartFile("file",new byte[]{(byte)0xc3,0x28}))).isInstanceOfSatisfying(AccountProblem.class,e->assertThat(e.code()).isEqualTo("INVALID_CSV")); }
 @Test void duplicateIncludesLogicalRecordNumber() {
  assertThatThrownBy(()->reader.loadStudentsFromCsv(csv("studentId,name,classType,email\n01,A,true,a\n01,B,false,b\n")))
   .isInstanceOfSatisfying(AccountProblem.class,e->{assertThat(e.code()).isEqualTo("DUPLICATE_STUDENT");assertThat(e.details().getFirst().get("row")).isEqualTo(3L);});
 }
 @Test void headerOnlyRosterIsValidEmptyImport() { assertThat(reader.loadStudentsFromCsv(csv("studentId,name,classType,email\n"))).isEmpty(); }
}

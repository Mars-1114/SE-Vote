package com.isslab.se_form_backend.web;
import com.isslab.se_form_backend.web.account.AccountErrors;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
class ApiErrorLocalizationTest {
    @Test void localizedFieldReasonsPreserveMachineReadableFieldAndCsvRow() {
        var body = AccountErrors.body("INVALID_REQUEST", "untrusted exception payload", List.of(
                Map.of("field", "presentOrder", "row", 3, "reason", "must be a positive JSON integer")));
        var error = (Map<?, ?>) body.get("error");
        assertThat(error.get("code")).isEqualTo("INVALID_REQUEST");
        assertThat(error.get("message")).isEqualTo("請求內容不符合規定。");
        var detail = (Map<?, ?>) ((List<?>) error.get("details")).getFirst();
        assertThat(detail.get("field")).isEqualTo("presentOrder");
        assertThat(detail.get("row")).isEqualTo(3);
        assertThat(detail.get("reason")).isEqualTo("必須提供正整數，不接受文字或小數。");
        assertThat(body.toString()).doesNotContain("untrusted exception payload");
    }
}

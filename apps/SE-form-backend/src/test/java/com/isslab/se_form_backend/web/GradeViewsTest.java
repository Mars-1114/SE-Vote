package com.isslab.se_form_backend.web;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class GradeViewsTest {
    @Test void outputUsesOneHalfUpStepWithoutChangingRawGradeOrNull() {
        assertThat(GradeViews.display(88.25)).isEqualTo("88.3");
        assertThat(GradeViews.display(88.24)).isEqualTo("88.2");
        assertThat(GradeViews.display(88.249)).isEqualTo("88.2");
        assertThat(GradeViews.display(0.0)).isEqualTo("0.0");
        assertThat(GradeViews.display(100.0)).isEqualTo("100.0");
        assertThat(GradeViews.display(null)).isNull();
    }
}

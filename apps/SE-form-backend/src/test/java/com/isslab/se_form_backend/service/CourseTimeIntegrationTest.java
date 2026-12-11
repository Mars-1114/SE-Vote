package com.isslab.se_form_backend.service;

import com.isslab.se_form_backend.entity.FormSubmissionEntity;
import com.isslab.se_form_backend.helper.CsvWriter;
import com.isslab.se_form_backend.model.FormSubmission;
import com.isslab.se_form_backend.model.PresenterGrade;
import com.isslab.se_form_backend.model.ReviewerGrade;
import com.isslab.se_form_backend.repository.PresenterRepository;
import com.isslab.se_form_backend.service.impl.FormProcessingService;
import com.isslab.se_form_backend.service.impl.PresenterService;
import com.isslab.se_form_backend.util.CourseTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class CourseTimeIntegrationTest {
    private final CourseTime time = new CourseTime(Clock.fixed(Instant.parse("2026-09-13T16:00:00Z"), ZoneOffset.UTC));

    @Test
    void presenterServiceUsesTheInjectedClock() {
        PresenterService service = new PresenterService(mock(PresenterRepository.class), mock(AbstractStudentService.class), time);
        ReflectionTestUtils.setField(service, "SEMESTER_START_DAY", "2026-09-07");
        assertThat(service.getCurrentWeek()).isEqualTo("2");
    }

    @Test
    void ignoresClientTimestampWhenSavingSubmission() {
        var submissions = mock(AbstractFormSubmissionService.class);
        var records = mock(AbstractFormScoreRecordService.class);
        var service = new FormProcessingService(submissions, records, mock(AbstractStudentService.class), time);
        when(submissions.getFormId("115502001", "2")).thenReturn(17L);
        var input = FormSubmission.builder().submitterId("115502001").week("2")
                .scores(List.of()).comment("").submitDateTime("client-local-time").build();
        service.process(input);
        var saved = ArgumentCaptor.forClass(FormSubmissionEntity.class);
        verify(submissions).save(saved.capture());
        assertThat(saved.getValue().getSubmitDateTime()).isEqualTo("2026-09-14T00:00:00+08:00");
    }

    @Test
    void everyExportUsesTheInjectedUtcPlusEightFilename(@TempDir Path directory) throws Exception {
        var writer = new CsvWriter(time);
        var presenter = PresenterGrade.builder().presenterId("115552001").grade(90.0).build();
        writer.writePresenterGrades(List.of(presenter), directory.toString(), "2");
        writer.writeReviewerGrades(List.of(ReviewerGrade.builder().reviewerId("115502001").grades(List.of(presenter)).build()), directory.toString(), "2");
        writer.writeFormSubmissions(List.of(), directory.toString(), "2");
        writer.writeScoreRecords(List.of(), directory.toString(), "2");
        try (var files = Files.list(directory.resolve("2"))) {
            assertThat(files.map(path -> path.getFileName().toString()).toList())
                    .hasSize(4).allMatch(name -> name.endsWith("20260914T000000+0800.csv"));
        }
    }
}

package com.isslab.se_form_backend.grading;

import com.isslab.se_form_backend.audit.WorkflowErrorReporter;
import com.isslab.se_form_backend.service.impl.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WeeklyGradingServiceTest {
    @Test void transactionProxyFailuresAreReportedExactlyOnceAndRethrownUnchanged() {
        var worker = mock(WeeklyGradingTransactions.class);
        var errors = mock(WorkflowErrorReporter.class);
        var service = new WeeklyGradingService(worker, errors);
        var failure = new IllegalStateException("synthetic transaction/commit failure");
        when(worker.conclude(14)).thenThrow(failure);
        when(worker.approveLeave("R1", 14)).thenThrow(failure);
        when(worker.overrideReviewer("R1", 14)).thenThrow(failure);
        when(worker.recalculatePresenters(14)).thenThrow(failure);
        assertThatThrownBy(() -> service.conclude(14)).isSameAs(failure);
        assertThatThrownBy(() -> service.approveLeave("R1", 14)).isSameAs(failure);
        assertThatThrownBy(() -> service.overrideReviewer("R1", 14)).isSameAs(failure);
        assertThatThrownBy(() -> service.recalculatePresenters(14)).isSameAs(failure);
        verify(errors).report("conclude", 14, null, failure);
        verify(errors).report("approveLeave", 14, "R1", failure);
        verify(errors).report("overrideReviewer", 14, "R1", failure);
        verify(errors).report("recalculatePresenters", 14, null, failure);
        verifyNoMoreInteractions(errors);
    }
}

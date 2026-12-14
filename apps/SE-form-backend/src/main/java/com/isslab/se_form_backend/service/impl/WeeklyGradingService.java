package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.audit.WorkflowErrorReporter;
import com.isslab.se_form_backend.grading.WeeklyGradingResults.*;
import org.springframework.stereotype.Service;
import java.util.function.Supplier;

/** Call this boundary, not the transaction worker: catches commit failures after rollback as well. */
@Service
public class WeeklyGradingService {
    private final WeeklyGradingTransactions transactions;
    private final WorkflowErrorReporter errors;

    public WeeklyGradingService(WeeklyGradingTransactions transactions, WorkflowErrorReporter errors) {
        this.transactions = transactions;
        this.errors = errors;
    }

    public Conclusion conclude(int week) { return run("conclude", week, null, () -> transactions.conclude(week)); }
    public Leave approveLeave(String studentId, int week) {
        return run("approveLeave", week, studentId, () -> transactions.approveLeave(studentId, week));
    }
    public OverrideResult overrideReviewer(String reviewerId, int week) {
        return run("overrideReviewer", week, reviewerId, () -> transactions.overrideReviewer(reviewerId, week));
    }
    public Recalculation recalculatePresenters(int week) {
        return run("recalculatePresenters", week, null, () -> transactions.recalculatePresenters(week));
    }

    private <T> T run(String operation, int week, String id, Supplier<T> work) {
        try { return work.get(); }
        catch (RuntimeException failure) {
            errors.report(operation, week, id, failure);
            throw failure;
        }
    }
}

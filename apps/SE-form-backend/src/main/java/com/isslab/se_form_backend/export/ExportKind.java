package com.isslab.se_form_backend.export;

import com.isslab.se_form_backend.web.account.AccountProblem;

public enum ExportKind {
    REVIEWER_GRADES("reviewer-grades", "week", "reviewerId", "supportA", "supportC", "grade"),
    PRESENTER_GRADES("presenter-grades", "week", "presenterId", "grade"),
    SUBMISSIONS("submissions", "week", "reviewerId", "bestPresenterId", "worstPresenterId", "comment", "submissionDateTime"),
    VOTES("votes", "week", "reviewerId", "presenterId", "score"),
    ABSENCES("absences", "week", "studentId", "leave");

    private final String value;
    private final String[] header;

    ExportKind(String value, String... header) {
        this.value = value;
        this.header = header;
    }

    public String value() { return value; }
    public String[] header() { return header.clone(); }

    public static ExportKind parse(String value) {
        for (var kind : values()) if (kind.value.equals(value)) return kind;
        throw AccountProblem.invalid("kind", "unsupported export kind");
    }
}

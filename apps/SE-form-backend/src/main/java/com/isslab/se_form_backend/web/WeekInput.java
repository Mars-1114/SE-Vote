package com.isslab.se_form_backend.web;

import com.isslab.se_form_backend.web.account.AccountProblem;

public final class WeekInput {
    private WeekInput() { }

    public static int parse(String text) {
        if (!text.matches("[0-9]+")) throw AccountProblem.invalid("week", "must use positive decimal integer syntax");
        try {
            int week = Integer.parseInt(text);
            if (week > 0) return week;
        } catch (NumberFormatException ignored) { }
        throw AccountProblem.invalid("week", "must be a positive 32-bit integer");
    }

    public static void requireValid(int week) {
        if (week <= 0) throw AccountProblem.invalid("week", "must be a positive integer");
    }
}

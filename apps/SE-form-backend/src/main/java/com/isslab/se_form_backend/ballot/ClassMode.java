package com.isslab.se_form_backend.ballot;

public enum ClassMode {
    NO_CLASS, ROLL_CALL, VOTING;

    public static ClassMode forPresenterCount(int count) {
        return switch (count) {
            case 0 -> NO_CLASS;
            case 1 -> ROLL_CALL;
            case 2, 3, 4 -> VOTING;
            default -> throw new IllegalStateException("Expected zero to four participating presenters");
        };
    }
}

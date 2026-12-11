package com.isslab.se_form_backend.repository;

/** Prevent old callers from writing obsolete tables during the staged redesign. */
public class LegacyPersistenceUnavailableException extends UnsupportedOperationException {
    public LegacyPersistenceUnavailableException() {
        super("Legacy persistence is unavailable after T03. Use persistence.repository; caller workflows are replaced in T04-T13.");
    }
}

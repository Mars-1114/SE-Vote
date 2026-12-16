package com.isslab.se_form_backend.export;

/** Paths are relative to the configured category root; never expose a host path. */
public record ExportResult(int week, String kind, String fileName, String relativePath,
                           int rowCount, String encoding, String generatedAt) { }

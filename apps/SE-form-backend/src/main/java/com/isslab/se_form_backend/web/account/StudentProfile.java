package com.isslab.se_form_backend.web.account;

/** Public profile only: never return persistence entities or credential fields. */
public record StudentProfile(String studentId, String name, Boolean classType, String email) { }

package com.isslab.se_form_backend.entity;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
/** Compile-only legacy DTO. The mapped T03 entities live in persistence.entity. */
@Deprecated
public class FormSubmissionEntity {
    private Long id;

    private String submitterId;
    private String week;
    private String submitDateTime;
    private String comment;
}

package com.isslab.se_form_backend.entity;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
/** Compile-only legacy DTO. The mapped T03 entities live in persistence.entity. */
@Deprecated
public class FormScoreRecordEntity {
    private Long id;

    private Long formId;
    private String score;
    private String reviewerId;
    private String presenterId;
}

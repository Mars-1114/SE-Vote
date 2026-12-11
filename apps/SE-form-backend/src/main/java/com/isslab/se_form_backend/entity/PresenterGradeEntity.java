package com.isslab.se_form_backend.entity;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
/** Compile-only legacy DTO. The mapped T03 entities live in persistence.entity. */
@Deprecated
public class PresenterGradeEntity {

    private Long id;

    private String presenterId;
    private String week;
    private int presentOrder;
    private double grade;

    private boolean participate;
}

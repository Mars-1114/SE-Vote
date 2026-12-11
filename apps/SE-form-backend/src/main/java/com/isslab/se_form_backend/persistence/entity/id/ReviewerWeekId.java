package com.isslab.se_form_backend.persistence.entity.id;

import lombok.*;
import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReviewerWeekId implements Serializable {
    private static final long serialVersionUID = 1L;
    private String reviewerId;
    private Integer week;
}

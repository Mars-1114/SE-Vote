package com.isslab.se_form_backend.persistence.entity.id;

import lombok.*;
import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PresenterWeekId implements Serializable {
    private static final long serialVersionUID = 1L;
    private String presenterId;
    private Integer week;
}

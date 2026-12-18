-- Fresh PostgreSQL schema only. No DROP, backfill, or legacy-table migration.
-- The guard and all DDL run in one transaction; any existing table stops setup.
BEGIN;

DO $$
BEGIN
    IF current_schema() IS NULL THEN
        RAISE EXCEPTION 'Select an empty target schema before initializing SE-Vote';
    END IF;
    IF EXISTS (
        SELECT 1 FROM pg_class c
        JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = current_schema() AND c.relkind IN ('r', 'p')
    ) THEN
        RAISE EXCEPTION 'SE-Vote initialization requires an empty schema; existing tables are not modified';
    END IF;
END $$;

CREATE TABLE student (
    student_id varchar(255) PRIMARY KEY,
    name varchar(255) NOT NULL,
    class_type boolean NOT NULL,
    email varchar(255) NOT NULL
);

CREATE TABLE presenter (
    presenter_id varchar(255) NOT NULL,
    week integer NOT NULL CHECK (week > 0),
    present_order integer NOT NULL CHECK (present_order > 0),
    PRIMARY KEY (presenter_id, week),
    CONSTRAINT fk_presenter_student FOREIGN KEY (presenter_id) REFERENCES student(student_id)
);

CREATE TABLE reviewer (
    reviewer_id varchar(255) PRIMARY KEY,
    password_hashed varchar(255) NOT NULL,
    must_change_password boolean NOT NULL DEFAULT true,
    credential_version uuid NOT NULL DEFAULT gen_random_uuid(),
    is_qualified boolean NOT NULL DEFAULT true,
    CONSTRAINT fk_reviewer_student FOREIGN KEY (reviewer_id) REFERENCES student(student_id)
);

CREATE TABLE presenter_grade (
    presenter_id varchar(255) NOT NULL,
    week integer NOT NULL CHECK (week > 0),
    grade double precision CHECK (grade >= 0 AND grade <= 100),
    PRIMARY KEY (presenter_id, week),
    CONSTRAINT fk_presenter_grade_schedule FOREIGN KEY (presenter_id, week) REFERENCES presenter(presenter_id, week)
);

CREATE TABLE reviewer_grade (
    reviewer_id varchar(255) NOT NULL,
    week integer NOT NULL CHECK (week > 0),
    support_a double precision CHECK (support_a >= 0 AND support_a <= 1),
    support_c double precision CHECK (support_c >= 0 AND support_c <= 1),
    grade double precision CHECK (grade >= 0 AND grade <= 100),
    PRIMARY KEY (reviewer_id, week),
    CONSTRAINT fk_reviewer_grade_reviewer FOREIGN KEY (reviewer_id) REFERENCES reviewer(reviewer_id)
);

CREATE TABLE form_submission (
    reviewer_id varchar(255) NOT NULL,
    week integer NOT NULL CHECK (week > 0),
    best_presenter_id varchar(255),
    worst_presenter_id varchar(255),
    comment varchar(200) NOT NULL DEFAULT '',
    submission_date_time timestamp(0) with time zone NOT NULL,
    PRIMARY KEY (reviewer_id, week),
    CONSTRAINT ck_submission_choices CHECK (
        (best_presenter_id IS NULL AND worst_presenter_id IS NULL)
        OR (best_presenter_id IS NOT NULL AND worst_presenter_id IS NOT NULL AND best_presenter_id <> worst_presenter_id)
    ),
    CONSTRAINT fk_submission_reviewer FOREIGN KEY (reviewer_id) REFERENCES reviewer(reviewer_id),
    CONSTRAINT fk_submission_best FOREIGN KEY (best_presenter_id, week) REFERENCES presenter(presenter_id, week),
    CONSTRAINT fk_submission_worst FOREIGN KEY (worst_presenter_id, week) REFERENCES presenter(presenter_id, week)
);

CREATE TABLE absence (
    student_id varchar(255) NOT NULL,
    week integer NOT NULL CHECK (week > 0),
    leave boolean NOT NULL DEFAULT false,
    PRIMARY KEY (student_id, week),
    CONSTRAINT fk_absence_student FOREIGN KEY (student_id) REFERENCES student(student_id)
);

COMMIT;

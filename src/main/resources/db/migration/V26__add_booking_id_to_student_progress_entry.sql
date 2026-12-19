alter table student_progress_entry
    add column booking_id uuid,
    add column updated_at timestamp with time zone;

alter table student_progress_entry
    add constraint uq_student_progress_entry_booking_id unique (booking_id);

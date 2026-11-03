-- =================================================================================
-- V7: Trainer & Member Attendance Register + Hierarchical Staff Role Authorization
-- =================================================================================

CREATE TABLE trainer_check_ins (
    id UUID PRIMARY KEY,
    trainer_user_id UUID NOT NULL,
    check_in_date DATE NOT NULL,
    check_in_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    check_out_time TIMESTAMP,
    checked_in_by_user_id UUID,
    notes VARCHAR(500),
    CONSTRAINT fk_trainer_checkin_trainer FOREIGN KEY (trainer_user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_trainer_checkin_staff FOREIGN KEY (checked_in_by_user_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT uq_trainer_checkin_date UNIQUE (trainer_user_id, check_in_date)
);

CREATE INDEX idx_trainer_check_ins_date ON trainer_check_ins(check_in_date);
CREATE INDEX idx_trainer_check_ins_trainer ON trainer_check_ins(trainer_user_id);


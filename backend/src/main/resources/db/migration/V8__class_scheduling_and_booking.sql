-- =================================================================================
-- V8: Class Scheduling & Booking Engine with Waitlist and Capacity Management
-- =================================================================================

CREATE TABLE gym_classes (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    category VARCHAR(50) NOT NULL DEFAULT 'General',
    default_capacity INT NOT NULL DEFAULT 20,
    default_duration_minutes INT NOT NULL DEFAULT 60,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE class_schedules (
    id UUID PRIMARY KEY,
    gym_class_id UUID NOT NULL,
    trainer_user_id UUID NOT NULL,
    room VARCHAR(100) NOT NULL DEFAULT 'Main Studio',
    start_time TIMESTAMP NOT NULL,
    end_time TIMESTAMP NOT NULL,
    capacity INT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'SCHEDULED',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_schedule_class FOREIGN KEY (gym_class_id) REFERENCES gym_classes(id) ON DELETE CASCADE,
    CONSTRAINT fk_schedule_trainer FOREIGN KEY (trainer_user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE class_bookings (
    id UUID PRIMARY KEY,
    schedule_id UUID NOT NULL,
    member_profile_id UUID NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'CONFIRMED',
    waitlist_position INT,
    booked_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    cancelled_at TIMESTAMP,
    CONSTRAINT fk_booking_schedule FOREIGN KEY (schedule_id) REFERENCES class_schedules(id) ON DELETE CASCADE,
    CONSTRAINT fk_booking_member FOREIGN KEY (member_profile_id) REFERENCES member_profiles(id) ON DELETE CASCADE,
    CONSTRAINT uq_schedule_member_active UNIQUE (schedule_id, member_profile_id)
);

CREATE INDEX idx_schedules_start_time ON class_schedules(start_time);
CREATE INDEX idx_schedules_trainer ON class_schedules(trainer_user_id);
CREATE INDEX idx_schedules_status ON class_schedules(status);

CREATE INDEX idx_bookings_schedule ON class_bookings(schedule_id);
CREATE INDEX idx_bookings_member ON class_bookings(member_profile_id);
CREATE INDEX idx_bookings_status ON class_bookings(status);


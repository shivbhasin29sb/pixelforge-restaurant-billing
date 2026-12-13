-- =====================================================================
-- StageCraft: Theatre Production & Rehearsal Coordination System
-- DBMS Course Project (24CSE0209) - MySQL Workbench Script
-- =====================================================================

DROP DATABASE IF EXISTS stagecraft_db;
CREATE DATABASE stagecraft_db;
USE stagecraft_db;

-- ---------------------------------------------------------------------
-- 1. DDL & CONSTRAINTS (3NF / BCNF Normalized Tables)
-- ---------------------------------------------------------------------

CREATE TABLE productions (
    production_id INT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(120) NOT NULL UNIQUE,
    genre VARCHAR(50) NOT NULL,
    director_name VARCHAR(100) NOT NULL,
    premiere_date DATE NOT NULL,
    budget DECIMAL(10, 2) NOT NULL CHECK (budget >= 0),
    status ENUM('Planning', 'Rehearsing', 'Running', 'Completed') NOT NULL DEFAULT 'Planning'
);

CREATE TABLE members (
    member_id INT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL,
    role_type ENUM('Actor', 'Director', 'Stage_Manager', 'Technician', 'Costume_Designer') NOT NULL,
    phone VARCHAR(20) NOT NULL UNIQUE,
    email VARCHAR(100) NOT NULL UNIQUE,
    hourly_rate DECIMAL(8, 2) NOT NULL DEFAULT 0.00 CHECK (hourly_rate >= 0)
);

CREATE TABLE venues (
    venue_id INT AUTO_INCREMENT PRIMARY KEY,
    venue_name VARCHAR(100) NOT NULL UNIQUE,
    location VARCHAR(120) NOT NULL,
    seating_capacity INT NOT NULL CHECK (seating_capacity > 0),
    hourly_rental DECIMAL(8, 2) NOT NULL CHECK (hourly_rental >= 0)
);

CREATE TABLE scenes (
    scene_id INT AUTO_INCREMENT PRIMARY KEY,
    production_id INT NOT NULL,
    act_number INT NOT NULL CHECK (act_number > 0),
    scene_number INT NOT NULL CHECK (scene_number > 0),
    scene_title VARCHAR(120) NOT NULL,
    est_duration_mins INT NOT NULL CHECK (est_duration_mins > 0),
    UNIQUE (production_id, act_number, scene_number),
    CONSTRAINT fk_scene_production
        FOREIGN KEY (production_id) REFERENCES productions(production_id)
        ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE TABLE cast_assignments (
    assignment_id INT AUTO_INCREMENT PRIMARY KEY,
    production_id INT NOT NULL,
    member_id INT NOT NULL,
    character_or_duty VARCHAR(100) NOT NULL,
    is_lead TINYINT(1) NOT NULL DEFAULT 0,
    UNIQUE (production_id, member_id, character_or_duty),
    CONSTRAINT fk_assign_production
        FOREIGN KEY (production_id) REFERENCES productions(production_id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_assign_member
        FOREIGN KEY (member_id) REFERENCES members(member_id)
        ON DELETE RESTRICT ON UPDATE CASCADE
);

CREATE TABLE rehearsals (
    rehearsal_id INT AUTO_INCREMENT PRIMARY KEY,
    production_id INT NOT NULL,
    venue_id INT NOT NULL,
    scene_id INT NULL,
    rehearsal_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    focus_notes VARCHAR(255),
    rehearsal_status ENUM('Scheduled', 'Completed', 'Cancelled') NOT NULL DEFAULT 'Scheduled',
    CONSTRAINT chk_rehearsal_time CHECK (end_time > start_time),
    CONSTRAINT fk_reh_production
        FOREIGN KEY (production_id) REFERENCES productions(production_id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_reh_venue
        FOREIGN KEY (venue_id) REFERENCES venues(venue_id)
        ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_reh_scene
        FOREIGN KEY (scene_id) REFERENCES scenes(scene_id)
        ON DELETE SET NULL ON UPDATE CASCADE
);

CREATE TABLE rehearsal_attendance (
    attendance_id INT AUTO_INCREMENT PRIMARY KEY,
    rehearsal_id INT NOT NULL,
    member_id INT NOT NULL,
    attendance_status ENUM('Present', 'Late', 'Absent') NOT NULL DEFAULT 'Present',
    remarks VARCHAR(200),
    UNIQUE (rehearsal_id, member_id),
    CONSTRAINT fk_att_rehearsal
        FOREIGN KEY (rehearsal_id) REFERENCES rehearsals(rehearsal_id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_att_member
        FOREIGN KEY (member_id) REFERENCES members(member_id)
        ON DELETE CASCADE ON UPDATE CASCADE
);

-- Audit / Activity Log table populated by Trigger & Cursor procedure
CREATE TABLE activity_logs (
    log_id INT AUTO_INCREMENT PRIMARY KEY,
    event_type VARCHAR(60) NOT NULL,
    reference_id INT NULL,
    details VARCHAR(255) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ---------------------------------------------------------------------
-- 2. INDEXES (Secondary / Composite Indexes for Query Performance)
-- ---------------------------------------------------------------------

CREATE INDEX idx_rehearsals_date_venue ON rehearsals(rehearsal_date, venue_id);
CREATE INDEX idx_rehearsals_production ON rehearsals(production_id, rehearsal_status);
CREATE INDEX idx_attendance_member_status ON rehearsal_attendance(member_id, attendance_status);

-- ---------------------------------------------------------------------
-- 3. DML SEED DATA
-- ---------------------------------------------------------------------

INSERT INTO productions (title, genre, director_name, premiere_date, budget, status) VALUES
('Echoes of Autumn', 'Drama', 'Ananya Sharma', '2026-12-20', 85000.00, 'Rehearsing'),
('Midnight at Metro', 'Thriller', 'Rohan Verma', '2027-01-10', 120000.00, 'Rehearsing'),
('Comedy of Errors Remix', 'Comedy', 'Ananya Sharma', '2027-02-05', 60000.00, 'Planning');

INSERT INTO members (full_name, role_type, phone, email, hourly_rate) VALUES
('Aarav Mehta', 'Actor', '9811100001', 'aarav.mehta@stagecraft.org', 500.00),
('Meera Nair', 'Actor', '9811100002', 'meera.nair@stagecraft.org', 550.00),
('Kabir Gill', 'Actor', '9811100003', 'kabir.gill@stagecraft.org', 450.00),
('Ananya Sharma', 'Director', '9811100004', 'ananya.sharma@stagecraft.org', 900.00),
('Rohan Verma', 'Director', '9811100005', 'rohan.verma@stagecraft.org', 950.00),
('Simran Kaur', 'Stage_Manager', '9811100006', 'simran.kaur@stagecraft.org', 600.00),
('Devansh Roy', 'Technician', '9811100007', 'devansh.roy@stagecraft.org', 400.00),
('Tara Sen', 'Costume_Designer', '9811100008', 'tara.sen@stagecraft.org', 480.00);

INSERT INTO venues (venue_name, location, seating_capacity, hourly_rental) VALUES
('Main Auditorium', 'Cultural Block - Ground Floor', 350, 2500.00),
('Black Box Studio', 'Arts Wing - Room 102', 80, 1200.00),
('Open Amphitheatre', 'Central Courtyard', 500, 1800.00);

INSERT INTO scenes (production_id, act_number, scene_number, scene_title, est_duration_mins) VALUES
(1, 1, 1, 'Rainy Station Reunion', 25),
(1, 1, 2, 'The Unsent Letter', 35),
(1, 2, 1, 'Final Curtain Confrontation', 40),
(2, 1, 1, 'Last Train Boarding', 30),
(2, 2, 1, 'Signal Failure in Tunnel', 45),
(3, 1, 1, 'Mistaken Twin Arrival', 20);

INSERT INTO cast_assignments (production_id, member_id, character_or_duty, is_lead) VALUES
(1, 1, 'Vikram (Lead)', 1),
(1, 2, 'Nandini (Lead)', 1),
(1, 6, 'Stage Coordination', 0),
(1, 7, 'Lighting & Sound Cue', 0),
(2, 2, 'Inspector Rhea (Lead)', 1),
(2, 3, 'Arjun (Co-Lead)', 1),
(2, 7, 'SFX & Spotlight', 0),
(3, 1, 'Antipholus', 1),
(3, 3, 'Dromio', 1),
(3, 8, 'Period Costumes', 0);

INSERT INTO rehearsals (production_id, venue_id, scene_id, rehearsal_date, start_time, end_time, focus_notes, rehearsal_status) VALUES
(1, 2, 1, '2026-12-14', '14:00:00', '16:30:00', 'Blocking and emotional pacing', 'Completed'),
(1, 2, 2, '2026-12-15', '15:00:00', '17:00:00', 'Dialogue delivery and cue checks', 'Scheduled'),
(2, 1, 4, '2026-12-15', '10:00:00', '13:00:00', 'Full stage blocking with sound cues', 'Scheduled'),
(2, 2, 5, '2026-12-16', '11:00:00', '13:30:00', 'Tension pacing and lighting blackout', 'Scheduled'),
(3, 3, 6, '2026-12-17', '16:00:00', '18:00:00', 'Physical comedy timing', 'Scheduled');

INSERT INTO rehearsal_attendance (rehearsal_id, member_id, attendance_status, remarks) VALUES
(1, 1, 'Present', 'On time'),
(1, 2, 'Present', 'Prepared lines'),
(1, 6, 'Present', 'Notes logged'),
(1, 7, 'Late', 'Arrived 10 mins late'),
(2, 1, 'Present', NULL),
(2, 2, 'Present', NULL),
(3, 2, 'Present', NULL),
(3, 3, 'Absent', 'Informed stage manager');

-- ---------------------------------------------------------------------
-- 4. VIEWS & ANALYTICAL QUERIES (JOINS, GROUP BY/HAVING, SUBQUERIES)
-- ---------------------------------------------------------------------

CREATE OR REPLACE VIEW vw_rehearsal_schedule AS
SELECT
    r.rehearsal_id,
    p.title AS production_title,
    v.venue_name,
    COALESCE(s.scene_title, 'General Run-Through') AS scene_title,
    r.rehearsal_date,
    r.start_time,
    r.end_time,
    ROUND(TIMESTAMPDIFF(MINUTE, r.start_time, r.end_time) / 60.0, 2) AS duration_hours,
    r.rehearsal_status
FROM rehearsals r
INNER JOIN productions p ON r.production_id = p.production_id
INNER JOIN venues v ON r.venue_id = v.venue_id
LEFT JOIN scenes s ON r.scene_id = s.scene_id;

-- Check the view
SELECT * FROM vw_rehearsal_schedule ORDER BY rehearsal_date, start_time;

-- GROUP BY + HAVING: Productions with total scheduled rehearsal hours >= 2.0
SELECT
    p.title,
    COUNT(r.rehearsal_id) AS total_sessions,
    ROUND(SUM(TIMESTAMPDIFF(MINUTE, r.start_time, r.end_time)) / 60.0, 2) AS total_hours
FROM productions p
LEFT JOIN rehearsals r ON p.production_id = r.production_id AND r.rehearsal_status <> 'Cancelled'
GROUP BY p.production_id, p.title
HAVING total_hours >= 2.0;

-- Subquery: Members assigned to more than 1 production
SELECT full_name, role_type
FROM members
WHERE member_id IN (
    SELECT member_id
    FROM cast_assignments
    GROUP BY member_id
    HAVING COUNT(DISTINCT production_id) > 1
);

-- ---------------------------------------------------------------------
-- 5. FUNCTIONS, STORED PROCEDURES, CONTROL FLOW, CURSOR & TRIGGERS
-- ---------------------------------------------------------------------

DELIMITER //

-- Function: Calculate estimated venue rental cost for a single rehearsal
CREATE FUNCTION fn_rehearsal_venue_cost(p_rehearsal_id INT)
RETURNS DECIMAL(10, 2)
DETERMINISTIC
READS SQL DATA
BEGIN
    DECLARE v_hours DECIMAL(8, 2);
    DECLARE v_rate DECIMAL(8, 2);

    SELECT
        TIMESTAMPDIFF(MINUTE, r.start_time, r.end_time) / 60.0,
        v.hourly_rental
    INTO v_hours, v_rate
    FROM rehearsals r
    JOIN venues v ON r.venue_id = v.venue_id
    WHERE r.rehearsal_id = p_rehearsal_id;

    IF v_hours IS NULL OR v_rate IS NULL THEN
        RETURN 0.00;
    END IF;

    RETURN ROUND(v_hours * v_rate, 2);
END //

-- Stored Procedure with parameters, IF-ELSE & error handling:
-- Schedules a rehearsal only if the venue has no overlapping active rehearsal
CREATE PROCEDURE sp_schedule_rehearsal(
    IN p_prod_id INT,
    IN p_venue_id INT,
    IN p_scene_id INT,
    IN p_date DATE,
    IN p_start TIME,
    IN p_end TIME,
    IN p_notes VARCHAR(255),
    OUT p_message VARCHAR(200)
)
BEGIN
    DECLARE v_conflict_count INT DEFAULT 0;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        SET p_message = 'Error: Invalid input or foreign key constraint failed while scheduling rehearsal.';
    END;

    IF p_end <= p_start THEN
        SET p_message = 'Error: End time must be later than start time.';
    ELSE
        SELECT COUNT(*)
        INTO v_conflict_count
        FROM rehearsals
        WHERE venue_id = p_venue_id
          AND rehearsal_date = p_date
          AND rehearsal_status <> 'Cancelled'
          AND p_start < end_time
          AND p_end > start_time;

        IF v_conflict_count > 0 THEN
            SET p_message = 'Conflict: Venue is already booked during this time slot.';
        ELSE
            INSERT INTO rehearsals (
                production_id, venue_id, scene_id, rehearsal_date, start_time, end_time, focus_notes
            ) VALUES (
                p_prod_id, p_venue_id, p_scene_id, p_date, p_start, p_end, p_notes
            );
            SET p_message = 'Success: Rehearsal scheduled cleanly.';
        END IF;
    END IF;
END //

-- Stored Procedure using WHILE loop & CURSOR:
-- Summarizes absent/late counts for each member into activity_logs
CREATE PROCEDURE sp_log_attendance_summary()
BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE v_member_id INT;
    DECLARE v_name VARCHAR(100);
    DECLARE v_missed_count INT;
    DECLARE v_total_members INT DEFAULT 0;
    DECLARE v_counter INT DEFAULT 0;

    DECLARE cur_members CURSOR FOR
        SELECT member_id, full_name FROM members ORDER BY member_id;

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    SELECT COUNT(*) INTO v_total_members FROM members;

    OPEN cur_members;
    WHILE v_counter < v_total_members DO
        FETCH cur_members INTO v_member_id, v_name;
        IF done = 1 THEN
            SET v_counter = v_total_members;
        ELSE
            SELECT COUNT(*)
            INTO v_missed_count
            FROM rehearsal_attendance
            WHERE member_id = v_member_id
              AND attendance_status IN ('Absent', 'Late');

            IF v_missed_count > 0 THEN
                INSERT INTO activity_logs (event_type, reference_id, details)
                VALUES (
                    'ATTENDANCE_ALERT',
                    v_member_id,
                    CONCAT(v_name, ' has ', v_missed_count, ' late/absent rehearsal record(s).')
                );
            END IF;
            SET v_counter = v_counter + 1;
        END IF;
    END WHILE;
    CLOSE cur_members;
END //

-- Trigger: Automatically log whenever a rehearsal status changes
CREATE TRIGGER trg_after_rehearsal_status_update
AFTER UPDATE ON rehearsals
FOR EACH ROW
BEGIN
    IF OLD.rehearsal_status <> NEW.rehearsal_status THEN
        INSERT INTO activity_logs (event_type, reference_id, details)
        VALUES (
            'REHEARSAL_STATUS_CHANGE',
            NEW.rehearsal_id,
            CONCAT('Rehearsal #', NEW.rehearsal_id, ' changed from ', OLD.rehearsal_status, ' to ', NEW.rehearsal_status, '.')
        );
    END IF;
END //

DELIMITER ;

-- ---------------------------------------------------------------------
-- 6. TESTING ROUTINES & TRANSACTION (ACID) DEMO
-- ---------------------------------------------------------------------

-- Test Function
SELECT rehearsal_id, production_title, fn_rehearsal_venue_cost(rehearsal_id) AS estimated_venue_cost
FROM vw_rehearsal_schedule;

-- Test Conflict Detection (Overlaps with Rehearsal #3 on 2026-12-15 at Venue 1 from 10:00 to 13:00)
CALL sp_schedule_rehearsal(1, 1, 2, '2026-12-15', '11:30:00', '13:00:00', 'Overlapping test', @msg1);
SELECT @msg1 AS conflict_test_result;

-- Test Valid Scheduling (Venue 3 on 2026-12-18)
CALL sp_schedule_rehearsal(1, 3, 3, '2026-12-18', '10:00:00', '12:00:00', 'Act 2 climax run', @msg2);
SELECT @msg2 AS valid_test_result;

-- Test Trigger by updating rehearsal status
UPDATE rehearsals SET rehearsal_status = 'Completed' WHERE rehearsal_id = 2;

-- Test Cursor + WHILE procedure
CALL sp_log_attendance_summary();
SELECT * FROM activity_logs ORDER BY log_id;

-- Test Transaction Rollback (Atomicity / ACID)
START TRANSACTION;
UPDATE productions SET budget = budget + 50000.00 WHERE production_id = 3;
-- Suppose budget approval is cancelled before committing:
ROLLBACK;

SELECT production_id, title, budget FROM productions WHERE production_id = 3;
ALTER TABLE t_exercise ADD COLUMN IF NOT EXISTS answer_indexes TEXT;
ALTER TABLE t_exercise_attempt ADD COLUMN IF NOT EXISTS picked_indexes TEXT;

CREATE TABLE IF NOT EXISTS t_exercise_submission (
    user_id VARCHAR(64) NOT NULL,
    submission_id VARCHAR(64) NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    result_json TEXT,
    PRIMARY KEY (user_id, submission_id)
);

CREATE TABLE IF NOT EXISTS t_exercise_mastery_credit (
    user_id VARCHAR(64) NOT NULL,
    exercise_id VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, exercise_id)
);

INSERT INTO t_exercise_mastery_credit (user_id, exercise_id)
SELECT DISTINCT user_id, exercise_id
FROM t_exercise_attempt
WHERE kp IS NOT NULL AND kp <> ''
ON CONFLICT (user_id, exercise_id) DO NOTHING;

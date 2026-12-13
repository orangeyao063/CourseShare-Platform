-- CourseShare openid can be 64 characters. The Agent adds a cs: prefix.
ALTER TABLE t_user ALTER COLUMN username TYPE VARCHAR(128);
ALTER TABLE t_knowledge_base
    ALTER COLUMN created_by TYPE VARCHAR(128),
    ALTER COLUMN updated_by TYPE VARCHAR(128);
ALTER TABLE t_knowledge_document
    ALTER COLUMN created_by TYPE VARCHAR(128),
    ALTER COLUMN updated_by TYPE VARCHAR(128);
ALTER TABLE t_knowledge_chunk
    ALTER COLUMN created_by TYPE VARCHAR(128),
    ALTER COLUMN updated_by TYPE VARCHAR(128);
ALTER TABLE t_study_task ALTER COLUMN created_by TYPE VARCHAR(128);
ALTER TABLE t_exercise_set ALTER COLUMN created_by TYPE VARCHAR(128);

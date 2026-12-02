-- Hibernate adds columns without renaming the old ones. Preserve the data before it updates the schema.
DO $migration$
DECLARE
    old_column text;
    new_column text;
BEGIN
    IF to_regclass('posts') IS NULL THEN
        RETURN;
    END IF;

    LOCK TABLE posts IN ACCESS EXCLUSIVE MODE;
    FOR old_column, new_column IN
        VALUES ('type', 'post_type'), ('locationx', 'location_x'), ('locationy', 'location_y')
    LOOP
        IF EXISTS (
            SELECT 1 FROM pg_attribute
            WHERE attrelid = 'posts'::regclass AND attname = old_column AND NOT attisdropped
        ) AND NOT EXISTS (
            SELECT 1 FROM pg_attribute
            WHERE attrelid = 'posts'::regclass AND attname = new_column AND NOT attisdropped
        ) THEN
            EXECUTE format('ALTER TABLE posts RENAME COLUMN %I TO %I', old_column, new_column);
        END IF;
    END LOOP;
END
$migration$^^

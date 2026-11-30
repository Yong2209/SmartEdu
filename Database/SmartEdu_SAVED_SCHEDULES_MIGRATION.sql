-- Run once against an existing SmartEdu database before deploying the backend
-- version that stores personal, manually entered weekly schedules.
IF COL_LENGTH(N'dbo.saved_schedules', N'snapshot_json') IS NULL
BEGIN
    ALTER TABLE dbo.saved_schedules
        ADD snapshot_json NVARCHAR(MAX) NULL;
END;
GO

ALTER TABLE dbo.saved_schedules
    ALTER COLUMN schedule_option_id BIGINT NULL;
GO

IF EXISTS (
    SELECT 1
    FROM sys.key_constraints
    WHERE name = N'uq_saved_schedules_user_option'
      AND parent_object_id = OBJECT_ID(N'dbo.saved_schedules')
)
BEGIN
    ALTER TABLE dbo.saved_schedules
        DROP CONSTRAINT uq_saved_schedules_user_option;
END;
GO

IF EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = N'uq_saved_schedules_user_option'
      AND object_id = OBJECT_ID(N'dbo.saved_schedules')
)
BEGIN
    DROP INDEX uq_saved_schedules_user_option ON dbo.saved_schedules;
END;
GO

SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET ARITHABORT ON;
SET NUMERIC_ROUNDABORT OFF;
GO

CREATE UNIQUE NONCLUSTERED INDEX uq_saved_schedules_user_option
    ON dbo.saved_schedules (user_id, schedule_option_id)
    WHERE schedule_option_id IS NOT NULL;
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.check_constraints
    WHERE name = N'ck_saved_schedules_source'
      AND parent_object_id = OBJECT_ID(N'dbo.saved_schedules')
)
BEGIN
    ALTER TABLE dbo.saved_schedules
        ADD CONSTRAINT ck_saved_schedules_source
        CHECK (
            (schedule_option_id IS NOT NULL AND snapshot_json IS NULL)
            OR (schedule_option_id IS NULL AND snapshot_json IS NOT NULL)
        );
END;
GO

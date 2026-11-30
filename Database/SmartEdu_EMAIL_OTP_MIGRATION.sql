-- Run once against an existing SmartEdu database before deploying the OTP changes.
-- Existing reset codes receive an attempt count of zero and remain usable until expiry.
IF COL_LENGTH(N'dbo.password_reset_tokens', N'attempt_count') IS NULL
BEGIN
    ALTER TABLE dbo.password_reset_tokens
        ADD attempt_count INT NOT NULL
            CONSTRAINT df_password_reset_tokens_attempt_count DEFAULT (0) WITH VALUES;
END;
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.check_constraints
    WHERE name = N'chk_password_reset_attempt_count'
      AND parent_object_id = OBJECT_ID(N'dbo.password_reset_tokens')
)
BEGIN
    ALTER TABLE dbo.password_reset_tokens
        ADD CONSTRAINT chk_password_reset_attempt_count
        CHECK (attempt_count >= 0);
END;
GO

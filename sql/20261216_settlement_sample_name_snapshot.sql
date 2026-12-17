-- Add nullable sample name snapshots for SQL Server 2014 and later.
-- Existing rows keep NULL because the original names were not recorded.

IF COL_LENGTH('dbo.stlm_test', 'sample_name') IS NULL
    ALTER TABLE dbo.stlm_test ADD sample_name NVARCHAR(50) NULL;

IF COL_LENGTH('dbo.stlm_test_temp', 'sample_name') IS NULL
    ALTER TABLE dbo.stlm_test_temp ADD sample_name NVARCHAR(50) NULL;
GO

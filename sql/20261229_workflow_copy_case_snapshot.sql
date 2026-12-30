-- 财务抄送快照字段，适用于 SQL Server 2014。
SET XACT_ABORT ON;
BEGIN TRANSACTION;

IF OBJECT_ID(N'dbo.wf_copy_case', N'U') IS NULL
    THROW 51000, N'请先部署财务抄送基础表。', 1;

IF COL_LENGTH(N'dbo.wf_copy_case', N'reason') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD reason NVARCHAR(240) NULL;

IF COL_LENGTH(N'dbo.wf_copy_case', N'amount') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD amount DECIMAL(19,4) NULL;

IF COL_LENGTH(N'dbo.wf_copy_case', N'apply_name') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD apply_name NVARCHAR(100) NULL;

IF COL_LENGTH(N'dbo.wf_copy_case', N'apply_time') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD apply_time DATETIME2(7) NULL;

IF COL_LENGTH(N'dbo.wf_copy_case', N'content') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD content NVARCHAR(MAX) NULL;

COMMIT TRANSACTION;

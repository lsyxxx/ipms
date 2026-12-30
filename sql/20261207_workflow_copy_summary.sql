-- 启动新版 IPMS 前在目标业务库执行，兼容 SQL Server 2014。
IF COL_LENGTH(N'dbo.SysMessage', N'workflow_summary') IS NULL
BEGIN
    ALTER TABLE dbo.SysMessage ADD workflow_summary NVARCHAR(MAX) NULL;
END;

-- 微信服务号一次性绑定码，兼容 SQL Server 2014。
IF OBJECT_ID(N'dbo.wechat_official_account_binding_code', N'U') IS NOT NULL
BEGIN
    IF OBJECT_ID(N'dbo.wx_oa_code', N'U') IS NOT NULL
        THROW 51000, N'服务号绑定码的新旧表同时存在，请核对数据后再迁移。', 1;
    EXEC sys.sp_rename N'dbo.wechat_official_account_binding_code', N'wx_oa_code', N'OBJECT';
END;

IF OBJECT_ID(N'dbo.wx_oa_code', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.wx_oa_code (
        code VARCHAR(32) COLLATE Latin1_General_100_BIN2 NOT NULL PRIMARY KEY,
        user_id NVARCHAR(64) NOT NULL,
        app_id VARCHAR(64) COLLATE Latin1_General_100_BIN2 NOT NULL,
        open_id VARCHAR(128) COLLATE Latin1_General_100_BIN2 NULL,
        expires_at DATETIME2(7) NOT NULL
    );
    CREATE INDEX ix_wx_oa_binding_code_expiry ON dbo.wx_oa_code (expires_at);
END;

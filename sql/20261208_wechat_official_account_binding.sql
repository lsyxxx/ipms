-- 员工与微信服务号的绑定关系，兼容 SQL Server 2014。
IF OBJECT_ID(N'dbo.wechat_official_account_binding', N'U') IS NOT NULL
BEGIN
    IF OBJECT_ID(N'dbo.wx_oa_bind', N'U') IS NOT NULL
        THROW 51000, N'服务号绑定的新旧表同时存在，请核对数据后再迁移。', 1;
    EXEC sys.sp_rename N'dbo.wechat_official_account_binding', N'wx_oa_bind', N'OBJECT';
END;

IF OBJECT_ID(N'dbo.wx_oa_bind', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.wx_oa_bind (
        id BIGINT IDENTITY(1, 1) NOT NULL PRIMARY KEY,
        user_id NVARCHAR(64) NOT NULL,
        app_id VARCHAR(64) COLLATE Latin1_General_100_BIN2 NOT NULL,
        open_id VARCHAR(128) COLLATE Latin1_General_100_BIN2 NOT NULL,
        bound_time DATETIME2(7) NOT NULL,
        CONSTRAINT uq_wx_oa_binding_user UNIQUE (app_id, user_id),
        CONSTRAINT uq_wx_oa_binding_openid UNIQUE (app_id, open_id)
    );
END;

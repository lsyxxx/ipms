-- 微信服务号通知队列、回执和关注状态，兼容 SQL Server 2014。
IF OBJECT_ID(N'dbo.wx_oa_bind', N'U') IS NULL
    THROW 51000, N'请先执行服务号绑定表脚本。', 1;

IF OBJECT_ID(N'dbo.wechat_oa_notification', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.wx_oa_msg', N'U') IS NOT NULL
    THROW 51000, N'服务号通知的新旧表同时存在，请核对数据后再迁移。', 1;

IF OBJECT_ID(N'dbo.wechat_oa_notification_receipt', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.wx_oa_receipt', N'U') IS NOT NULL
    THROW 51000, N'服务号回执的新旧表同时存在，请核对数据后再迁移。', 1;

IF COL_LENGTH(N'dbo.wx_oa_bind', N'followed') IS NULL
    ALTER TABLE dbo.wx_oa_bind
        ADD followed BIT NOT NULL CONSTRAINT df_wx_oa_binding_followed DEFAULT (1);

IF OBJECT_ID(N'dbo.wechat_oa_notification', N'U') IS NOT NULL
    EXEC sys.sp_rename N'dbo.wechat_oa_notification', N'wx_oa_msg', N'OBJECT';

IF OBJECT_ID(N'dbo.wechat_oa_notification_receipt', N'U') IS NOT NULL
    EXEC sys.sp_rename N'dbo.wechat_oa_notification_receipt', N'wx_oa_receipt', N'OBJECT';

IF OBJECT_ID(N'dbo.wx_oa_msg', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.wx_oa_msg (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        app_id VARCHAR(64) COLLATE Latin1_General_100_BIN2 NOT NULL,
        event_key VARCHAR(160) COLLATE Latin1_General_100_BIN2 NOT NULL,
        user_id NVARCHAR(64) NOT NULL,
        kind VARCHAR(16) NOT NULL,
        source_id VARCHAR(64) NOT NULL,
        process_key VARCHAR(64) NULL,
        process_name NVARCHAR(100) NULL,
        task_name NVARCHAR(100) NULL,
        business_id NVARCHAR(64) NULL,
        create_time DATETIME2(7) NOT NULL,
        next_attempt_time DATETIME2(7) NOT NULL,
        update_time DATETIME2(7) NOT NULL,
        attempt_count INT NOT NULL,
        state VARCHAR(16) NOT NULL,
        wechat_message_id VARCHAR(64) COLLATE Latin1_General_100_BIN2 NULL,
        wechat_error_code INT NULL,
        result_message NVARCHAR(160) NULL,
        CONSTRAINT uq_wx_oa_notification_event UNIQUE (app_id, event_key, user_id)
    );
    CREATE INDEX ix_wx_oa_notification_due
        ON dbo.wx_oa_msg (app_id, state, next_attempt_time, id);
END;

IF OBJECT_ID(N'dbo.wx_oa_receipt', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.wx_oa_receipt (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        app_id VARCHAR(64) COLLATE Latin1_General_100_BIN2 NOT NULL,
        wechat_message_id VARCHAR(64) COLLATE Latin1_General_100_BIN2 NOT NULL,
        delivered BIT NOT NULL,
        create_time DATETIME2(7) NOT NULL,
        CONSTRAINT uq_wx_oa_notification_receipt UNIQUE (app_id, wechat_message_id)
    );
END;

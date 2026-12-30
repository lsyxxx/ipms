SET XACT_ABORT ON;
BEGIN TRANSACTION;

IF OBJECT_ID(N'dbo.wx_oa_union_binding', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.wx_oa_union_binding (
        identity_key VARCHAR(193) COLLATE Latin1_General_100_BIN2 NOT NULL PRIMARY KEY,
        app_id VARCHAR(64) NOT NULL,
        open_id VARCHAR(128) COLLATE Latin1_General_100_BIN2 NULL,
        user_id NVARCHAR(64) NULL,
        expires_at DATETIME2(7) NULL
    );

    CREATE INDEX ix_wx_oa_union_follower ON dbo.wx_oa_union_binding (app_id, open_id);
    CREATE INDEX ix_wx_oa_union_request ON dbo.wx_oa_union_binding (app_id, user_id);
END;

COMMIT TRANSACTION;

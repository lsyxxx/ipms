-- 服务号短期扫码绑定请求。兼容 SQL Server 2014。
SET XACT_ABORT ON;
BEGIN TRANSACTION;

IF OBJECT_ID(N'dbo.wx_oa_bind_qr', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.wx_oa_bind_qr (
        req_key NVARCHAR(129) NOT NULL PRIMARY KEY,
        user_id NVARCHAR(64) NOT NULL,
        scene VARCHAR(48) COLLATE Latin1_General_100_BIN2 NOT NULL UNIQUE,
        expires_at DATETIME2(7) NOT NULL,
        status VARCHAR(16) NOT NULL
    );
END;

COMMIT TRANSACTION;

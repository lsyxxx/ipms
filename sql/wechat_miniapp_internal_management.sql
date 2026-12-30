-- 微信小程序内部管理：财务抄送、服务号提醒和 UnionID 自动绑定。
-- 适用于已有 IPMS 基础表的 SQL Server 2014 或更高版本业务库。
-- 在 SSMS 普通查询窗口选定目标 IPMS 业务库后运行。
-- 升级旧版抄送时，先停止旧版应用写入配置。
-- 每段独立编译，确保后续段落能识别前一段的表结构变更。
SET XACT_ABORT ON;

BEGIN TRY
    BEGIN TRANSACTION;

    -- 1. 20261130_workflow_copy.sql
    EXEC sys.sp_executesql N'
-- 财务流程抄送配置、发送记录和核对索引，兼容 SQL Server 2014。
SET XACT_ABORT ON;
SET QUOTED_IDENTIFIER ON;
BEGIN TRANSACTION;

IF OBJECT_ID(N''dbo.wf_copy_config'', N''U'') IS NULL
BEGIN
    CREATE TABLE dbo.wf_copy_config (
        id BIGINT IDENTITY(1, 1) NOT NULL PRIMARY KEY,
        process_key VARCHAR(64) NOT NULL,
        effective_time DATETIME2(7) NOT NULL,
        create_user_id NVARCHAR(64) NOT NULL,
        recipient_ids NVARCHAR(MAX) NOT NULL
    );
END;

-- 旧部署按配置版本回填名单，源表保留作备份。
IF COL_LENGTH(N''dbo.wf_copy_config'', N''recipient_ids'') IS NULL
    ALTER TABLE dbo.wf_copy_config ADD recipient_ids NVARCHAR(MAX) NULL;

IF OBJECT_ID(N''dbo.wf_copy_config_user'', N''U'') IS NOT NULL
BEGIN
    -- 逐 UTF-16 码元转义，保留原顺序并兼容 SQL Server 2014。
    EXEC sys.sp_executesql N''
WITH digits(n) AS (
    SELECT n FROM (VALUES (0), (1), (2), (3), (4), (5), (6), (7)) AS values8(n)
), positions(n) AS (
    SELECT a.n * 8 + b.n + 1 FROM digits AS a CROSS JOIN digits AS b
)
UPDATE c
SET recipient_ids = N''''['''' + COALESCE(STUFF((
    SELECT N'''',"'''' + (
        SELECT CASE
            WHEN ch.code_point BETWEEN 32 AND 126 AND ch.code_point NOT IN (34, 92)
                THEN NCHAR(ch.code_point)
            ELSE N''''\u'''' + CONVERT(VARCHAR(4), CONVERT(BINARY(2), ch.code_point), 2)
        END AS [text()]
        FROM positions AS p
        CROSS APPLY (VALUES (UNICODE(SUBSTRING(u.user_id COLLATE Latin1_General_100_BIN2, p.n, 1)))) AS ch(code_point)
        WHERE p.n <= DATALENGTH(u.user_id) / 2
        ORDER BY p.n
        FOR XML PATH(''''''''), TYPE
    ).value(''''.'''', ''''NVARCHAR(MAX)'''') + N''''"'''' AS [text()]
    FROM dbo.wf_copy_config_user AS u
    WHERE u.m_id = c.id
    ORDER BY u.id
    FOR XML PATH(''''''''), TYPE
).value(''''.'''', ''''NVARCHAR(MAX)''''), 1, 1, N''''''''), N'''''''') + N'''']''''
FROM dbo.wf_copy_config AS c
WHERE c.recipient_ids IS NULL;'';
END;

EXEC sys.sp_executesql N''UPDATE dbo.wf_copy_config SET recipient_ids = N''''[]'''' WHERE recipient_ids IS NULL;'';

IF COLUMNPROPERTY(OBJECT_ID(N''dbo.wf_copy_config''), N''recipient_ids'', ''AllowsNull'') = 1
    ALTER TABLE dbo.wf_copy_config ALTER COLUMN recipient_ids NVARCHAR(MAX) NOT NULL;

IF OBJECT_ID(N''dbo.wf_copy_case'', N''U'') IS NULL
BEGIN
    CREATE TABLE dbo.wf_copy_case (
        process_instance_id NVARCHAR(64) NOT NULL PRIMARY KEY,
        process_key VARCHAR(64) NOT NULL,
        entity_id NVARCHAR(64) NOT NULL,
        end_time DATETIME2(7) NOT NULL,
        config_id BIGINT NULL,
        status VARCHAR(16) NOT NULL,
        failure_count INT NOT NULL,
        last_error NVARCHAR(500) NULL,
        next_attempt_time DATETIME2(7) NULL
    );
END;

IF OBJECT_ID(N''dbo.wf_copy_delivery'', N''U'') IS NULL
BEGIN
    CREATE TABLE dbo.wf_copy_delivery (
        id BIGINT IDENTITY(1, 1) NOT NULL PRIMARY KEY,
        m_id NVARCHAR(64) NOT NULL,
        user_id NVARCHAR(64) NOT NULL,
        status VARCHAR(16) NOT NULL,
        failure_count INT NOT NULL,
        last_attempt_time DATETIME2(7) NULL,
        next_attempt_time DATETIME2(7) NULL,
        last_error NVARCHAR(500) NULL,
        sent_time DATETIME2(7) NULL,
        message_id NVARCHAR(64) NULL
    );
END;

-- 独立验证约束和索引，兼容 Hibernate 已提前建表的部署环境。
IF OBJECT_ID(N''dbo.fk_wf_copy_case_config'', N''F'') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD CONSTRAINT fk_wf_copy_case_config
        FOREIGN KEY (config_id) REFERENCES dbo.wf_copy_config (id);

IF OBJECT_ID(N''dbo.fk_wf_copy_delivery_case'', N''F'') IS NULL
    ALTER TABLE dbo.wf_copy_delivery ADD CONSTRAINT fk_wf_copy_delivery_case
        FOREIGN KEY (m_id) REFERENCES dbo.wf_copy_case (process_instance_id);

IF OBJECT_ID(N''dbo.uq_wf_copy_delivery_user'', N''UQ'') IS NULL
    ALTER TABLE dbo.wf_copy_delivery ADD CONSTRAINT uq_wf_copy_delivery_user UNIQUE (m_id, user_id);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.wf_copy_config'') AND name = N''ix_wf_copy_config_effective''
)
    CREATE INDEX ix_wf_copy_config_effective
        ON dbo.wf_copy_config (process_key, effective_time DESC, id DESC);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.wf_copy_case'') AND name = N''ix_wf_copy_case_due''
)
    CREATE INDEX ix_wf_copy_case_due
        ON dbo.wf_copy_case (status, next_attempt_time, process_instance_id);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.wf_copy_delivery'') AND name = N''ix_wf_copy_delivery_due''
)
    CREATE INDEX ix_wf_copy_delivery_due
        ON dbo.wf_copy_delivery (status, next_attempt_time, id);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.ACT_HI_PROCINST'') AND name = N''ix_wf_copy_history_finish''
)
    CREATE INDEX ix_wf_copy_history_finish
        ON dbo.ACT_HI_PROCINST (PROC_DEF_KEY_, END_TIME_)
        INCLUDE (PROC_INST_ID_, STATE_);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.wf_rbs'') AND name = N''ix_wf_rbs_copy_instance''
)
    CREATE INDEX ix_wf_rbs_copy_instance
        ON dbo.wf_rbs (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.wf_trip_main'') AND name = N''ix_wf_trip_main_copy_instance''
)
    CREATE INDEX ix_wf_trip_main_copy_instance
        ON dbo.wf_trip_main (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.wf_pay_voucher'') AND name = N''ix_wf_pay_voucher_copy_instance''
)
    CREATE INDEX ix_wf_pay_voucher_copy_instance
        ON dbo.wf_pay_voucher (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.wf_loan'') AND name = N''ix_wf_loan_copy_instance''
)
    CREATE INDEX ix_wf_loan_copy_instance
        ON dbo.wf_loan (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.wf_inv'') AND name = N''ix_wf_inv_copy_instance''
)
    CREATE INDEX ix_wf_inv_copy_instance
        ON dbo.wf_inv (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.wf_inv_offset'') AND name = N''ix_wf_inv_offset_copy_instance''
)
    CREATE INDEX ix_wf_inv_offset_copy_instance
        ON dbo.wf_inv_offset (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N''dbo.wf_pur_main'') AND name = N''ix_wf_pur_main_copy_instance''
)
    CREATE INDEX ix_wf_pur_main_copy_instance
        ON dbo.wf_pur_main (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (SELECT 1 FROM dbo.Role WHERE Id = ''JS_WF_COPY_ADMIN'')
BEGIN
    INSERT INTO dbo.Role (Id, Name, Status, CreateTime)
    VALUES (''JS_WF_COPY_ADMIN'', N''财务抄送管理'', 1, GETDATE());
END;

COMMIT TRANSACTION;
';

    -- 2. 20261207_workflow_copy_summary.sql
    EXEC sys.sp_executesql N'
-- 启动新版 IPMS 前在目标业务库执行，兼容 SQL Server 2014。
IF COL_LENGTH(N''dbo.SysMessage'', N''workflow_summary'') IS NULL
BEGIN
    ALTER TABLE dbo.SysMessage ADD workflow_summary NVARCHAR(MAX) NULL;
END;
';

    -- 3. 20261208_wechat_official_account_binding.sql
    EXEC sys.sp_executesql N'
-- 员工与微信服务号的绑定关系，兼容 SQL Server 2014。
IF OBJECT_ID(N''dbo.wechat_official_account_binding'', N''U'') IS NOT NULL
BEGIN
    IF OBJECT_ID(N''dbo.wx_oa_bind'', N''U'') IS NOT NULL
        THROW 51000, N''服务号绑定的新旧表同时存在，请核对数据后再迁移。'', 1;
    EXEC sys.sp_rename N''dbo.wechat_official_account_binding'', N''wx_oa_bind'', N''OBJECT'';
END;

IF OBJECT_ID(N''dbo.wx_oa_bind'', N''U'') IS NULL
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
';

    -- 4. 20261208_wechat_oa_notification.sql
    EXEC sys.sp_executesql N'
-- 微信服务号通知队列、回执和关注状态，兼容 SQL Server 2014。
IF OBJECT_ID(N''dbo.wx_oa_bind'', N''U'') IS NULL
    THROW 51000, N''请先执行服务号绑定表脚本。'', 1;

IF OBJECT_ID(N''dbo.wechat_oa_notification'', N''U'') IS NOT NULL
   AND OBJECT_ID(N''dbo.wx_oa_msg'', N''U'') IS NOT NULL
    THROW 51000, N''服务号通知的新旧表同时存在，请核对数据后再迁移。'', 1;

IF OBJECT_ID(N''dbo.wechat_oa_notification_receipt'', N''U'') IS NOT NULL
   AND OBJECT_ID(N''dbo.wx_oa_receipt'', N''U'') IS NOT NULL
    THROW 51000, N''服务号回执的新旧表同时存在，请核对数据后再迁移。'', 1;

IF COL_LENGTH(N''dbo.wx_oa_bind'', N''followed'') IS NULL
    ALTER TABLE dbo.wx_oa_bind
        ADD followed BIT NOT NULL CONSTRAINT df_wx_oa_binding_followed DEFAULT (1);

IF OBJECT_ID(N''dbo.wechat_oa_notification'', N''U'') IS NOT NULL
    EXEC sys.sp_rename N''dbo.wechat_oa_notification'', N''wx_oa_msg'', N''OBJECT'';

IF OBJECT_ID(N''dbo.wechat_oa_notification_receipt'', N''U'') IS NOT NULL
    EXEC sys.sp_rename N''dbo.wechat_oa_notification_receipt'', N''wx_oa_receipt'', N''OBJECT'';

IF OBJECT_ID(N''dbo.wx_oa_msg'', N''U'') IS NULL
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

IF OBJECT_ID(N''dbo.wx_oa_receipt'', N''U'') IS NULL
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
';

    -- 5. 20261229_wechat_official_account_union_binding.sql
    EXEC sys.sp_executesql N'
SET XACT_ABORT ON;
BEGIN TRANSACTION;

IF OBJECT_ID(N''dbo.wx_oa_union_binding'', N''U'') IS NULL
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
';

    -- 6. 20261229_workflow_copy_case_snapshot.sql
    EXEC sys.sp_executesql N'
-- 财务抄送快照字段，适用于 SQL Server 2014。
SET XACT_ABORT ON;
BEGIN TRANSACTION;

IF OBJECT_ID(N''dbo.wf_copy_case'', N''U'') IS NULL
    THROW 51000, N''请先部署财务抄送基础表。'', 1;

IF COL_LENGTH(N''dbo.wf_copy_case'', N''reason'') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD reason NVARCHAR(240) NULL;

IF COL_LENGTH(N''dbo.wf_copy_case'', N''amount'') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD amount DECIMAL(19,4) NULL;

IF COL_LENGTH(N''dbo.wf_copy_case'', N''apply_name'') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD apply_name NVARCHAR(100) NULL;

IF COL_LENGTH(N''dbo.wf_copy_case'', N''apply_time'') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD apply_time DATETIME2(7) NULL;

IF COL_LENGTH(N''dbo.wf_copy_case'', N''content'') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD content NVARCHAR(MAX) NULL;

COMMIT TRANSACTION;
';

    -- 7. 20261230_wechat_official_account_bind_qr.sql
    EXEC sys.sp_executesql N'
-- 服务号短期扫码绑定请求。兼容 SQL Server 2014。
SET XACT_ABORT ON;
BEGIN TRANSACTION;

IF OBJECT_ID(N''dbo.wx_oa_bind_qr'', N''U'') IS NULL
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
';

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0
        ROLLBACK TRANSACTION;
    THROW;
END CATCH;

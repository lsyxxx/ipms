-- 财务流程抄送配置、发送记录和核对索引，兼容 SQL Server 2014。
SET XACT_ABORT ON;
SET QUOTED_IDENTIFIER ON;
BEGIN TRANSACTION;

IF OBJECT_ID(N'dbo.wf_copy_config', N'U') IS NULL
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
IF COL_LENGTH(N'dbo.wf_copy_config', N'recipient_ids') IS NULL
    ALTER TABLE dbo.wf_copy_config ADD recipient_ids NVARCHAR(MAX) NULL;

IF OBJECT_ID(N'dbo.wf_copy_config_user', N'U') IS NOT NULL
BEGIN
    -- 逐 UTF-16 码元转义，保留原顺序并兼容 SQL Server 2014。
    EXEC sys.sp_executesql N'
WITH digits(n) AS (
    SELECT n FROM (VALUES (0), (1), (2), (3), (4), (5), (6), (7)) AS values8(n)
), positions(n) AS (
    SELECT a.n * 8 + b.n + 1 FROM digits AS a CROSS JOIN digits AS b
)
UPDATE c
SET recipient_ids = N''['' + COALESCE(STUFF((
    SELECT N'',"'' + (
        SELECT CASE
            WHEN ch.code_point BETWEEN 32 AND 126 AND ch.code_point NOT IN (34, 92)
                THEN NCHAR(ch.code_point)
            ELSE N''\u'' + CONVERT(VARCHAR(4), CONVERT(BINARY(2), ch.code_point), 2)
        END AS [text()]
        FROM positions AS p
        CROSS APPLY (VALUES (UNICODE(SUBSTRING(u.user_id COLLATE Latin1_General_100_BIN2, p.n, 1)))) AS ch(code_point)
        WHERE p.n <= DATALENGTH(u.user_id) / 2
        ORDER BY p.n
        FOR XML PATH(''''), TYPE
    ).value(''.'', ''NVARCHAR(MAX)'') + N''"'' AS [text()]
    FROM dbo.wf_copy_config_user AS u
    WHERE u.m_id = c.id
    ORDER BY u.id
    FOR XML PATH(''''), TYPE
).value(''.'', ''NVARCHAR(MAX)''), 1, 1, N''''), N'''') + N'']''
FROM dbo.wf_copy_config AS c
WHERE c.recipient_ids IS NULL;';
END;

EXEC sys.sp_executesql N'UPDATE dbo.wf_copy_config SET recipient_ids = N''[]'' WHERE recipient_ids IS NULL;';

IF COLUMNPROPERTY(OBJECT_ID(N'dbo.wf_copy_config'), N'recipient_ids', 'AllowsNull') = 1
    ALTER TABLE dbo.wf_copy_config ALTER COLUMN recipient_ids NVARCHAR(MAX) NOT NULL;

IF OBJECT_ID(N'dbo.wf_copy_case', N'U') IS NULL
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

IF OBJECT_ID(N'dbo.wf_copy_delivery', N'U') IS NULL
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
IF OBJECT_ID(N'dbo.fk_wf_copy_case_config', N'F') IS NULL
    ALTER TABLE dbo.wf_copy_case ADD CONSTRAINT fk_wf_copy_case_config
        FOREIGN KEY (config_id) REFERENCES dbo.wf_copy_config (id);

IF OBJECT_ID(N'dbo.fk_wf_copy_delivery_case', N'F') IS NULL
    ALTER TABLE dbo.wf_copy_delivery ADD CONSTRAINT fk_wf_copy_delivery_case
        FOREIGN KEY (m_id) REFERENCES dbo.wf_copy_case (process_instance_id);

IF OBJECT_ID(N'dbo.uq_wf_copy_delivery_user', N'UQ') IS NULL
    ALTER TABLE dbo.wf_copy_delivery ADD CONSTRAINT uq_wf_copy_delivery_user UNIQUE (m_id, user_id);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.wf_copy_config') AND name = N'ix_wf_copy_config_effective'
)
    CREATE INDEX ix_wf_copy_config_effective
        ON dbo.wf_copy_config (process_key, effective_time DESC, id DESC);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.wf_copy_case') AND name = N'ix_wf_copy_case_due'
)
    CREATE INDEX ix_wf_copy_case_due
        ON dbo.wf_copy_case (status, next_attempt_time, process_instance_id);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.wf_copy_delivery') AND name = N'ix_wf_copy_delivery_due'
)
    CREATE INDEX ix_wf_copy_delivery_due
        ON dbo.wf_copy_delivery (status, next_attempt_time, id);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.ACT_HI_PROCINST') AND name = N'ix_wf_copy_history_finish'
)
    CREATE INDEX ix_wf_copy_history_finish
        ON dbo.ACT_HI_PROCINST (PROC_DEF_KEY_, END_TIME_)
        INCLUDE (PROC_INST_ID_, STATE_);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.wf_rbs') AND name = N'ix_wf_rbs_copy_instance'
)
    CREATE INDEX ix_wf_rbs_copy_instance
        ON dbo.wf_rbs (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.wf_trip_main') AND name = N'ix_wf_trip_main_copy_instance'
)
    CREATE INDEX ix_wf_trip_main_copy_instance
        ON dbo.wf_trip_main (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.wf_pay_voucher') AND name = N'ix_wf_pay_voucher_copy_instance'
)
    CREATE INDEX ix_wf_pay_voucher_copy_instance
        ON dbo.wf_pay_voucher (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.wf_loan') AND name = N'ix_wf_loan_copy_instance'
)
    CREATE INDEX ix_wf_loan_copy_instance
        ON dbo.wf_loan (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.wf_inv') AND name = N'ix_wf_inv_copy_instance'
)
    CREATE INDEX ix_wf_inv_copy_instance
        ON dbo.wf_inv (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.wf_inv_offset') AND name = N'ix_wf_inv_offset_copy_instance'
)
    CREATE INDEX ix_wf_inv_offset_copy_instance
        ON dbo.wf_inv_offset (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.wf_pur_main') AND name = N'ix_wf_pur_main_copy_instance'
)
    CREATE INDEX ix_wf_pur_main_copy_instance
        ON dbo.wf_pur_main (proc_inst_id)
        INCLUDE (id, biz_state, is_finished, is_del);

IF NOT EXISTS (SELECT 1 FROM dbo.Role WHERE Id = 'JS_WF_COPY_ADMIN')
BEGIN
    INSERT INTO dbo.Role (Id, Name, Status, CreateTime)
    VALUES ('JS_WF_COPY_ADMIN', N'财务抄送管理', 1, GETDATE());
END;

COMMIT TRANSACTION;

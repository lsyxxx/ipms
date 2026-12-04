:ON ERROR EXIT
/*
IPMS 财务流程数据库升级汇总（财务流程大改分支，SQL Server 2014）
适用于已建立 IPMS 基础业务表和 Camunda 历史表的数据库。
在 SSMS 的 SQLCMD 模式中选择目标业务库后执行，或使用：
    sqlcmd -S <服务器> -d <目标业务库> -E -b -f 65001 -i "sql/20261203_finance_workflow_upgrade.sql"
如果已部署旧版抄送功能，请先停止旧版应用写入配置。
各节在同一外层事务中执行，SQLCMD 遇到错误时退出，未提交的事务由 SQL Server 回滚。
已存在的费用分类编码跳过导入，审批路由只补充两个字段均为空的有效分类。
脚本初始化抄送表、索引和管理角色。收件人名单、角色授权及启用时间在部署时配置。
*/

SET NOCOUNT ON;
SET XACT_ABORT ON;
SET QUOTED_IDENTIFIER ON;

IF @@TRANCOUNT <> 0
    THROW 50002, N'请使用没有打开事务的新连接执行财务流程升级脚本。', 1;

DECLARE @MissingTable SYSNAME;

SELECT TOP (1) @MissingTable = required.table_name
FROM (VALUES
    (N'dbo.ACT_HI_PROCINST'),
    (N'dbo.Role'),
    (N'dbo.wf_rbs'),
    (N'dbo.wf_pay_voucher'),
    (N'dbo.wf_trip_main'),
    (N'dbo.wf_loan'),
    (N'dbo.wf_inv'),
    (N'dbo.wf_inv_offset'),
    (N'dbo.wf_pur_main'),
    (N'dbo.wf_pur_dtl')
) AS required(table_name)
WHERE OBJECT_ID(required.table_name, N'U') IS NULL
ORDER BY required.table_name;

IF @MissingTable IS NOT NULL
BEGIN
    DECLARE @MissingTableMessage NVARCHAR(2048) =
        N'目标库缺少基础表 ' + @MissingTable + N'，请确认目标库及基础表结构。';
    THROW 50003, @MissingTableMessage, 1;
END;

IF COL_LENGTH(N'dbo.wf_pur_dtl', N'm_id') IS NULL
    THROW 50004, N'目标库缺少采购明细关联列 dbo.wf_pur_dtl.m_id。', 1;

BEGIN TRANSACTION;
GO

-- 1. 费用分类主数据表（来源 sql/fi_expense_category.sql）
-- 费用分类表（SQL Server 2014 兼容）
IF OBJECT_ID(N'dbo.fi_expense_category', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.fi_expense_category (
        id              VARCHAR(36)   NOT NULL,
        code_           VARCHAR(64)   NOT NULL,
        name_           VARCHAR(128)  NOT NULL,
        approval_route_code NVARCHAR(64) NULL,
        approval_route_name NVARCHAR(20) NULL,
        sort_no         INT           NOT NULL CONSTRAINT DF_fi_expense_category_sort_no DEFAULT (0),
        enabled_        BIT           NOT NULL CONSTRAINT DF_fi_expense_category_enabled DEFAULT (1),
        deleted_        BIT           NOT NULL CONSTRAINT DF_fi_expense_category_deleted DEFAULT (0),
        remark_         VARCHAR(256)  NULL,
        create_userid   VARCHAR(36)   NULL,
        create_username VARCHAR(64)   NULL,
        create_date     DATETIME      NULL,
        update_userid   VARCHAR(36)   NULL,
        update_username VARCHAR(64)   NULL,
        update_date     DATETIME      NULL,
        CONSTRAINT PK_fi_expense_category PRIMARY KEY CLUSTERED (id),
        CONSTRAINT UQ_fi_expense_category_code UNIQUE (code_),
        CONSTRAINT UQ_fi_expense_category_name UNIQUE (name_)
    );

    CREATE INDEX idx_fi_exp_cat_code ON dbo.fi_expense_category (code_);
    CREATE INDEX idx_fi_exp_cat_enabled ON dbo.fi_expense_category (enabled_);
    CREATE INDEX idx_fi_exp_cat_sort ON dbo.fi_expense_category (sort_no);
END
GO

-- 已建表场景：补充名称唯一约束
IF OBJECT_ID(N'dbo.fi_expense_category', N'U') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys.indexes
       WHERE name = N'UQ_fi_expense_category_name'
         AND object_id = OBJECT_ID(N'dbo.fi_expense_category')
   )
BEGIN
    ALTER TABLE dbo.fi_expense_category
        ADD CONSTRAINT UQ_fi_expense_category_name UNIQUE (name_);
END
GO

-- 2. 费用分类初始化（来源 sql/fi_expense_category_import.sql）
/*
用途：导入桌面《费用分类.xls》中的费用分类主数据到 dbo.fi_expense_category。
来源：编码 + 费用分类，共 33 条，按 Excel 行序写入 sort_no。
兼容：SQL Server 2014。

注意：
1. 请先执行 sql/fi_expense_category.sql 建表（含 code_/name_ 唯一约束）。
2. 本脚本按 code_ 幂等：已存在同编号记录则跳过，不更新。
3. 执行前可按实际操作人修改 @Operator、@OperatorName。
*/

SET NOCOUNT ON;
SET XACT_ABORT ON;

DECLARE @Operator VARCHAR(36) = '00000000-0000-0000-0000-000000000000';
DECLARE @OperatorName VARCHAR(64) = '超级管理员';
DECLARE @Now DATETIME = GETDATE();

DECLARE @Source TABLE
(
    sort_no INT NOT NULL PRIMARY KEY,
    code_   VARCHAR(64) NOT NULL,
    name_   VARCHAR(128) NOT NULL
);

INSERT INTO @Source (sort_no, code_, name_) VALUES
(1,  '01', '办公用品费'),
(2,  '02', '差旅费'),
(3,  '03', '业务招待费'),
(4,  '04', '人员工资'),
(5,  '05', '人员社会保险费'),
(6,  '06', '实验室检测耗材费'),
(7,  '07', '市内交通费'),
(8,  '08', '人员公积金'),
(9,  '09', '试验设备设施维护费'),
(10, '10', '安全生产措施费'),
(11, '11', '车辆汽杂费'),
(12, '12', '外送检测费'),
(13, '13', '劳保费'),
(14, '14', '水电物业费'),
(15, '15', '员工福利费'),
(16, '16', '税费'),
(17, '17', '其他'),
(18, '18', '专利资质费'),
(19, '19', '技术服务费'),
(20, '20', '培训费'),
(21, '21', '咨询服务费'),
(22, '22', '委外工程劳务费'),
(23, '23', '维修改造费'),
(24, '24', '安全保险费'),
(25, '25', '房屋租赁费'),
(26, '26', '工会经费'),
(27, '27', '广告宣传费'),
(28, '28', '运费'),
(29, '29', '投标费'),
(30, '30', '设备采购费'),
(31, '31', '市场备用金'),
(32, '32', '市场劳务费'),
(33, '33', '项目评审费');

BEGIN TRAN;

INSERT INTO dbo.fi_expense_category
(
    id,
    code_,
    name_,
    sort_no,
    enabled_,
    remark_,
    create_userid,
    create_username,
    create_date,
    update_userid,
    update_username,
    update_date
)
SELECT
    CONVERT(VARCHAR(36), NEWID()),
    s.code_,
    s.name_,
    s.sort_no,
    1,
    NULL,
    @Operator,
    @OperatorName,
    @Now,
    @Operator,
    @OperatorName,
    @Now
FROM @Source s
WHERE NOT EXISTS (
    SELECT 1
    FROM dbo.fi_expense_category e
    WHERE e.code_ = s.code_
);

DECLARE @Inserted INT = @@ROWCOUNT;

COMMIT TRAN;

SELECT
    @Inserted AS inserted_count,
    (SELECT COUNT(1) FROM dbo.fi_expense_category) AS total_count;

SELECT
    e.code_,
    e.name_,
    e.sort_no,
    e.enabled_
FROM dbo.fi_expense_category e
ORDER BY e.sort_no, e.code_;
GO

-- 3. 费用分类审批路由（来源 sql/fi_expense_category_approval_routes.sql）
-- SQL Server 2014 兼容。用于已有费用分类主数据的数据库。
-- 依据《费用分类及审批-整理.xls》配置主数据中已核对的 32 项。
-- 表格中的“投标费（标书，代理服务费，投标保证金)”对应系统的“投标费”（29）。
-- “招待物资采购”和“评审会议费”缺少对应主数据，待确认后另行配置。

SET NOCOUNT ON;
SET XACT_ABORT ON;

BEGIN TRY
    BEGIN TRANSACTION;

    IF OBJECT_ID(N'dbo.fi_expense_category', N'U') IS NULL
    BEGIN
        ;THROW 50000, N'费用分类表不存在，请先建表并导入费用分类主数据。', 1;
    END;

    IF COL_LENGTH(N'dbo.fi_expense_category', N'approval_route_code') IS NULL
        ALTER TABLE dbo.fi_expense_category ADD approval_route_code NVARCHAR(64) NULL;

    IF COL_LENGTH(N'dbo.fi_expense_category', N'approval_route_name') IS NULL
        ALTER TABLE dbo.fi_expense_category ADD approval_route_name NVARCHAR(20) NULL;

    IF COL_LENGTH(N'dbo.fi_expense_category', N'deleted_') IS NULL
        ALTER TABLE dbo.fi_expense_category
            ADD deleted_ BIT NOT NULL CONSTRAINT DF_fi_expense_category_deleted DEFAULT (0);

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0
        ROLLBACK TRANSACTION;
    THROW;
END CATCH;
GO

DECLARE @RouteMapping TABLE (
    category_code VARCHAR(64) NOT NULL PRIMARY KEY,
    category_name NVARCHAR(128) NOT NULL,
    route_code NVARCHAR(64) NOT NULL
);

INSERT INTO @RouteMapping (category_code, category_name, route_code)
VALUES
    ('01', N'办公用品费',           N'DAILY'),
    ('02', N'差旅费',               N'DAILY'),
    ('06', N'实验室检测耗材费',     N'DAILY'),
    ('07', N'市内交通费',           N'DAILY'),
    ('09', N'试验设备设施维护费',   N'DAILY'),
    ('10', N'安全生产措施费',       N'DAILY'),
    ('11', N'车辆汽杂费',           N'DAILY'),
    ('13', N'劳保费',               N'DAILY'),
    ('15', N'员工福利费',           N'DAILY'),
    ('17', N'其他',                 N'DAILY'),
    ('18', N'专利资质费',           N'DAILY'),
    ('19', N'技术服务费',           N'DAILY'),
    ('20', N'培训费',               N'DAILY'),
    ('21', N'咨询服务费',           N'DAILY'),
    ('22', N'委外工程劳务费',       N'DAILY'),
    ('23', N'维修改造费',           N'DAILY'),
    ('24', N'安全保险费',           N'DAILY'),
    ('27', N'广告宣传费',           N'DAILY'),
    ('28', N'运费',                 N'DAILY'),
    ('05', N'人员社会保险费',       N'FIXED'),
    ('08', N'人员公积金',           N'FIXED'),
    ('14', N'水电物业费',           N'FIXED'),
    ('29', N'投标费',               N'FIXED'),
    ('32', N'市场劳务费',           N'MARKET'),
    ('33', N'项目评审费',           N'PRJ_STLM'),
    ('03', N'业务招待费',           N'PRJ_STLM'),
    ('25', N'房屋租赁费',           N'BULK'),
    ('30', N'设备采购费',           N'BULK'),
    ('31', N'市场备用金',           N'BULK'),
    ('12', N'外送检测费',           N'BULK'),
    ('04', N'人员工资',             N'BULK'),
    ('16', N'税费',                 N'BULK');

DECLARE @Routes TABLE (
    route_code NVARCHAR(64) NOT NULL PRIMARY KEY,
    route_name NVARCHAR(20) NOT NULL
);

INSERT INTO @Routes (route_code, route_name)
VALUES
    (N'DAILY',    N'日常费用'),
    (N'FIXED',    N'固定费用'),
    (N'MARKET',   N'市场开拓费'),
    (N'PRJ_STLM', N'项目结算费'),
    (N'BULK',     N'其他大宗费用');

BEGIN TRY
    BEGIN TRANSACTION;

    IF EXISTS (
        SELECT 1
        FROM @RouteMapping AS mapping
        LEFT JOIN dbo.fi_expense_category AS category WITH (UPDLOCK, HOLDLOCK)
            ON category.code_ = mapping.category_code
           AND category.name_ = mapping.category_name
        WHERE category.id IS NULL
    )
    BEGIN
        SELECT mapping.category_code, mapping.category_name AS expected_name, category.name_ AS actual_name
        FROM @RouteMapping AS mapping
        LEFT JOIN dbo.fi_expense_category AS category ON category.code_ = mapping.category_code
        WHERE category.id IS NULL OR category.name_ <> mapping.category_name;

        ;THROW 50001, N'费用分类编码和名称与目标库不一致，已取消更新。', 1;
    END;

    UPDATE category
    SET approval_route_code = route.route_code,
        approval_route_name = route.route_name
    FROM dbo.fi_expense_category AS category
    INNER JOIN @RouteMapping AS mapping
        ON category.code_ = mapping.category_code
       AND category.name_ = mapping.category_name
    INNER JOIN @Routes AS route ON route.route_code = mapping.route_code
    WHERE category.deleted_ = 0
      AND category.approval_route_code IS NULL
      AND category.approval_route_name IS NULL;

    DECLARE @UpdatedCount INT = @@ROWCOUNT;

    COMMIT TRANSACTION;

    SELECT @UpdatedCount AS updated_count;
    SELECT route.route_code, route.route_name, COUNT(1) AS category_count
    FROM @RouteMapping AS mapping
    INNER JOIN @Routes AS route ON route.route_code = mapping.route_code
    GROUP BY route.route_code, route.route_name
    ORDER BY route.route_code;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0
        ROLLBACK TRANSACTION;
    THROW;
END CATCH;
GO

-- 4. 报销与付款单据的费用分类快照（来源 sql/wf_expense_category_ref.sql）
-- 业务单据费用分类快照字段（SQL Server 2014 兼容）
-- 仅持久化 code/name，不存主数据 id

IF COL_LENGTH('dbo.wf_rbs', 'exp_cat_code') IS NULL
BEGIN
    ALTER TABLE dbo.wf_rbs ADD exp_cat_code VARCHAR(64) NULL;
END
GO

IF COL_LENGTH('dbo.wf_rbs', 'exp_cat_name') IS NULL
BEGIN
    ALTER TABLE dbo.wf_rbs ADD exp_cat_name VARCHAR(128) NULL;
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_wf_rbs_exp_cat_code' AND object_id = OBJECT_ID('dbo.wf_rbs'))
BEGIN
    CREATE INDEX idx_wf_rbs_exp_cat_code ON dbo.wf_rbs (exp_cat_code);
END
GO

IF COL_LENGTH('dbo.wf_pay_voucher', 'exp_cat_code') IS NULL
BEGIN
    ALTER TABLE dbo.wf_pay_voucher ADD exp_cat_code VARCHAR(64) NULL;
END
GO

IF COL_LENGTH('dbo.wf_pay_voucher', 'exp_cat_name') IS NULL
BEGIN
    ALTER TABLE dbo.wf_pay_voucher ADD exp_cat_name VARCHAR(128) NULL;
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_wf_pay_voucher_exp_cat_code' AND object_id = OBJECT_ID('dbo.wf_pay_voucher'))
BEGIN
    CREATE INDEX idx_wf_pay_voucher_exp_cat_code ON dbo.wf_pay_voucher (exp_cat_code);
END
GO

-- 5. 采购明细索引（来源 sql/20260915_purchase_detail_main_index.sql）
-- 采购申请：为采购明细关联主表字段增加索引
-- 方言：SQL Server 2014
-- 影响表：dbo.wf_pur_dtl
-- 用途：优化按采购主表 ID 关联明细及 EXISTS 子查询
-- 可重复执行：索引已存在时不重复创建

IF OBJECT_ID('dbo.wf_pur_dtl', 'U') IS NULL
BEGIN
    RAISERROR('表 dbo.wf_pur_dtl 不存在，无法创建索引 idx_wf_pur_dtl_m_id。', 16, 1);
END
ELSE IF COL_LENGTH('dbo.wf_pur_dtl', 'm_id') IS NULL
BEGIN
    RAISERROR('字段 dbo.wf_pur_dtl.m_id 不存在，无法创建索引 idx_wf_pur_dtl_m_id。', 16, 1);
END
ELSE IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE object_id = OBJECT_ID('dbo.wf_pur_dtl')
      AND name = 'idx_wf_pur_dtl_m_id'
)
BEGIN
    CREATE NONCLUSTERED INDEX idx_wf_pur_dtl_m_id
        ON dbo.wf_pur_dtl (m_id);
END;
GO

-- 6. 财务流程抄送（来源 sql/20261130_workflow_copy.sql）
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
GO

COMMIT TRANSACTION;
GO

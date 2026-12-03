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

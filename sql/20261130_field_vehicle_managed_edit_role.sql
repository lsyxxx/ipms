-- 野外用车管理角色初始化，兼容 SQL Server 2014。
-- 通过现有角色授权界面分配，重新登录后生效。
SET XACT_ABORT ON;

IF OBJECT_ID(N'dbo.Role', N'U') IS NULL
BEGIN
    THROW 50001, N'缺少现有 Role 表，请确认所连接业务数据库', 1;
END;

IF NOT EXISTS (SELECT 1 FROM dbo.Role WHERE Id = 'JS_OA_FIELD_VEHICLE_MANAGED_EDIT')
BEGIN
    INSERT INTO dbo.Role (Id, Name, Status, CreateTime)
    VALUES ('JS_OA_FIELD_VEHICLE_MANAGED_EDIT', N'野外用车管理', 1, GETDATE());
END;

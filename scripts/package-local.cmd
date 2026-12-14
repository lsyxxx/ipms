@echo off
setlocal
set "IPMS_LOCAL_PENDING="
pushd "%~dp0.." || exit /b 1

rem Keep the server's date-stamped copy step out of local builds.
call "%CD%\mvnw.cmd" -pl admin -am clean package -Dmaven.antrun.skip=true
if errorlevel 1 goto :failed

set "IPMS_ADMIN_JAR="
for %%F in ("admin\target\admin-*.jar") do (
    if exist "%%~fF" if /i "%%~xF"==".jar" (
        if defined IPMS_ADMIN_JAR (
            echo Multiple admin JARs found in admin\target. 1>&2
            goto :failed
        )
        set "IPMS_ADMIN_JAR=%%~fF"
    )
)
if not defined IPMS_ADMIN_JAR (
    echo The admin JAR was not found in admin\target. 1>&2
    goto :failed
)

set "IPMS_LOCAL_OUTPUT=%CD%\build\ipms-local"
if defined SERVICEDOCK_LOCAL_JAR_DIRECTORY set "IPMS_LOCAL_OUTPUT=%SERVICEDOCK_LOCAL_JAR_DIRECTORY%"
if not exist "%IPMS_LOCAL_OUTPUT%\." mkdir "%IPMS_LOCAL_OUTPUT%"
if errorlevel 1 goto :failed
set "IPMS_LOCAL_JAR=%IPMS_LOCAL_OUTPUT%\abt-admin-local.jar"
set "IPMS_LOCAL_PENDING=%IPMS_LOCAL_OUTPUT%\abt-admin-local-%RANDOM%-%RANDOM%.tmp"
copy /b /y "%IPMS_ADMIN_JAR%" "%IPMS_LOCAL_PENDING%" >nul
if errorlevel 1 goto :failed
move /y "%IPMS_LOCAL_PENDING%" "%IPMS_LOCAL_JAR%" >nul
if errorlevel 1 (
    echo Could not replace the local JAR. Close it if it is running and retry. 1>&2
    goto :failed
)

echo Local JAR: "%IPMS_LOCAL_JAR%"
popd
exit /b 0

:failed
if defined IPMS_LOCAL_PENDING if exist "%IPMS_LOCAL_PENDING%" del /q "%IPMS_LOCAL_PENDING%"
popd
exit /b 1

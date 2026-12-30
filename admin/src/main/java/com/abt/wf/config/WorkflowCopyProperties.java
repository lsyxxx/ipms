package com.abt.wf.config;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** 财务抄送启用开关和首次纳入核对的办结时间。 */
@Component
@ConfigurationProperties(prefix = "wf.copy")
@Getter
@Setter
@Slf4j
public class WorkflowCopyProperties {
    private boolean enabled;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime enabledFrom;

    @PostConstruct
    void reportConfiguration() {
        if (enabled && enabledFrom == null) {
            log.error("财务抄送未启动，请配置 wf.copy.enabled-from");
        }
    }

    public boolean isActive() {
        return enabled && enabledFrom != null;
    }
}

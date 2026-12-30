package com.abt.sys.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Map;

/** OA 服务号通知的开关、模板字段映射和关联小程序。 */
@Component
@ConfigurationProperties(prefix = "wechat.official-account.notification")
@Getter
@Setter
public class WeChatNotificationProperties {
    private boolean enabled;
    private boolean testEnabled;
    private String miniProgramAppId;
    private Template todo = new Template();
    private Template copy = new Template();

    /** 以公众号模板的实际字段名配置所需的业务值。 */
    @Getter
    @Setter
    public static class Template {
        private String id;
        private Map<String, Field> fields = Map.of();
    }

    /** 可用于模板的最小通知信息。 */
    public enum Field {
        TITLE, PROCESS_NAME, TASK_NAME, BUSINESS_ID, EVENT_TIME, APPLICANT_NAME, APPROVAL_SUBJECT, APPROVAL_TYPE
    }
}

package com.abt.wf.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/** 财务抄送专用线程池，队列满时交由定时核对恢复。 */
@Configuration(proxyBeanMethods = false)
public class WorkflowCopyExecutorConfig {
    @Bean("workflowCopyExecutor")
    public ThreadPoolTaskExecutor workflowCopyExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(64);
        executor.setThreadNamePrefix("wf-copy-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        return executor;
    }
}

package com.abt.wf.config;

import org.camunda.bpm.spring.boot.starter.configuration.impl.DefaultDeploymentConfiguration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 自动部署新的款项支付流程，保留旧 BPMN 文件以供查阅。
 */
@Component
public class WorkflowDeploymentConfiguration extends DefaultDeploymentConfiguration {

    @Override
    public Set<Resource> getDeploymentResources() {
        Set<Resource> resources = new LinkedHashSet<>(super.getDeploymentResources());
        boolean legacyIncluded = resources.removeIf(resource -> "rbsPay.bpmn".equals(resource.getFilename()));
        if (legacyIncluded && resources.stream().noneMatch(resource -> "rbsPay_test.bpmn".equals(resource.getFilename()))) {
            resources.add(new ClassPathResource("process/rbsPay_test.bpmn"));
        }
        return resources;
    }
}

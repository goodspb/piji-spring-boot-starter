package com.goodspb.piji.spring.boot;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** Checks that Spring Boot finds the auto-configuration by itself, as it does in an application. */
class DiscoveryTest {

    @Test
    void springBootFindsTheAutoConfiguration() {
        new ApplicationContextRunner()
                .withUserConfiguration(Application.class)
                .withPropertyValues("piji.model=faux/echo")
                .run(context -> assertThat(context).hasSingleBean(AgentFactory.class));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class Application {}
}

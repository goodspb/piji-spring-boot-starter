package com.goodspb.piji.spring.boot;

import static org.assertj.core.api.Assertions.assertThat;

import com.goodspb.piji.agent.Agent;
import com.goodspb.piji.agent.AgentOptions;
import com.goodspb.piji.agent.AgentTool;
import com.goodspb.piji.agent.ToolContext;
import com.goodspb.piji.agent.ToolResult;
import com.goodspb.piji.ai.Model;
import com.goodspb.piji.ai.ModelRegistry;
import com.goodspb.piji.ai.PijiAi;
import com.goodspb.piji.ai.ThinkingLevel;
import com.goodspb.piji.ai.provider.FauxProvider;
import com.goodspb.piji.ai.schema.Schema;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import tools.jackson.databind.JsonNode;

class PijiAutoConfigurationTest {

    private static final String MODEL = "piji.model=anthropic/claude-sonnet-5-5";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PijiAutoConfiguration.class));

    @Test
    void withoutAModelOnlyTheClientAndRegistryAreConfigured() {
        runner.run(context -> assertThat(context)
                .hasNotFailed()
                .hasSingleBean(PijiAi.class)
                .hasSingleBean(ModelRegistry.class)
                .doesNotHaveBean(Model.class)
                .doesNotHaveBean(AgentOptions.class)
                .doesNotHaveBean(AgentFactory.class));
    }

    @Test
    void appliesTheProperties() {
        runner.withPropertyValues(MODEL, "piji.system-prompt=Be brief.", "piji.thinking=high").run(context -> {
            AgentOptions options = context.getBean(AgentOptions.class);
            assertThat(options.model().provider()).isEqualTo("anthropic");
            assertThat(options.model().id()).isEqualTo("claude-sonnet-5-5");
            assertThat(options.systemPrompt()).isEqualTo("Be brief.");
            assertThat(options.thinking()).isEqualTo(ThinkingLevel.HIGH);
            assertThat(options.ai()).isSameAs(context.getBean(PijiAi.class));
        });
    }

    @Test
    void systemPromptAndThinkingAreOptional() {
        runner.withPropertyValues(MODEL).run(context -> {
            AgentOptions options = context.getBean(AgentOptions.class);
            assertThat(options.systemPrompt()).isNull();
            assertThat(options.thinking()).isEqualTo(ThinkingLevel.OFF);
            assertThat(options.tools()).isEmpty();
        });
    }

    @Test
    void anUnknownModelFailsAtStartup() {
        runner.withPropertyValues("piji.model=anthropic/nope").run(context -> assertThat(context)
                .getFailure()
                .rootCause()
                .hasMessageContaining("piji.model")
                .hasMessageContaining("anthropic/nope"));
    }

    @Test
    void collectsToolBeansInOrder() {
        runner.withUserConfiguration(Tools.class).withPropertyValues(MODEL).run(context -> assertThat(
                context.getBean(AgentOptions.class).tools()).extracting(AgentTool::name)
                .containsExactly("first", "second"));
    }

    @Test
    void theFactoryMakesANewAgentEachTime() {
        runner.withPropertyValues(MODEL).run(context -> {
            AgentFactory factory = context.getBean(AgentFactory.class);
            assertThat(factory.create()).isNotSameAs(factory.create());
            assertThat(context).doesNotHaveBean(Agent.class);
        });
    }

    @Test
    void userBeansReplaceTheDefaults() {
        runner.withUserConfiguration(Overrides.class).withPropertyValues(MODEL).run(context -> {
            AgentOptions options = context.getBean(AgentOptions.class);
            assertThat(options.model()).isEqualTo(FauxProvider.ECHO);
            assertThat(options.ai()).isSameAs(PijiAi.defaults());
            assertThat(context).hasSingleBean(PijiAi.class).hasSingleBean(Model.class);
        });
    }

    @Test
    void aModelBeanIsEnoughWithoutTheProperty() {
        runner.withUserConfiguration(Overrides.class)
                .run(context -> assertThat(context).hasSingleBean(AgentFactory.class));
    }

    @Test
    void userAgentOptionsReplaceTheDefault() {
        runner.withUserConfiguration(CustomOptions.class).run(context -> {
            assertThat(context).hasSingleBean(AgentOptions.class).hasSingleBean(AgentFactory.class);
            assertThat(context.getBean(AgentOptions.class).systemPrompt()).isEqualTo("custom");
        });
    }

    @Test
    void propertiesDoNotPrintTheApiKey() {
        var properties = new PijiProperties("a/b", "secret-key", null, ThinkingLevel.OFF);
        assertThat(properties.toString()).contains("a/b").doesNotContain("secret-key");
    }

    @Configuration(proxyBeanMethods = false)
    static class Tools {
        @Bean
        @Order(2)
        AgentTool second() {
            return new NamedTool("second");
        }

        @Bean
        @Order(1)
        AgentTool first() {
            return new NamedTool("first");
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class Overrides {
        @Bean
        PijiAi customAi() {
            return PijiAi.defaults();
        }

        @Bean
        Model customModel() {
            return FauxProvider.ECHO;
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomOptions {
        @Bean
        AgentOptions customOptions() {
            return AgentOptions.builder(FauxProvider.ECHO).systemPrompt("custom").build();
        }
    }

    private record NamedTool(String name) implements AgentTool {
        @Override
        public String label() {
            return name;
        }

        @Override
        public String description() {
            return name;
        }

        @Override
        public JsonNode parameters() {
            return Schema.object().build();
        }

        @Override
        public ToolResult execute(String toolCallId, JsonNode args, ToolContext ctx) {
            return ToolResult.text(name);
        }
    }
}

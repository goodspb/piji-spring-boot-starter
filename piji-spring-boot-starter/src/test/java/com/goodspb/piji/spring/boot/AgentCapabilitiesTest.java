package com.goodspb.piji.spring.boot;

import static org.assertj.core.api.Assertions.assertThat;

import com.goodspb.piji.agent.AfterToolCall;
import com.goodspb.piji.agent.Agent;
import com.goodspb.piji.agent.AgentTool;
import com.goodspb.piji.agent.BeforeToolCall;
import com.goodspb.piji.agent.LlmMessage;
import com.goodspb.piji.agent.ToolContext;
import com.goodspb.piji.agent.ToolResult;
import com.goodspb.piji.ai.Model;
import com.goodspb.piji.ai.PijiAi;
import com.goodspb.piji.ai.StopReason;
import com.goodspb.piji.ai.TextContent;
import com.goodspb.piji.ai.ThinkingLevel;
import com.goodspb.piji.ai.ToolResultMessage;
import com.goodspb.piji.ai.provider.FauxProvider;
import com.goodspb.piji.ai.schema.Schema;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

/** Runs agents against a scripted model that calls the {@code echo} tool once and then answers. */
class AgentCapabilitiesTest {

    private final CallLog log = new CallLog(new ArrayList<>());
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PijiAutoConfiguration.class))
            .withPropertyValues("piji.system-prompt=shared")
            .withBean(Model.class, () -> FauxProvider.SCRIPTED)
            .withBean(PijiAi.class, AgentCapabilitiesTest::scriptedAi)
            .withBean(CallLog.class, () -> log)
            .withBean(AgentTool.class, () -> new EchoTool("echo", log));

    @Test
    void theFirstBlockingHookWinsAndTheToolDoesNotRun() {
        runner.withUserConfiguration(BeforeHooks.class).run(context -> {
            ToolResultMessage result = runTool(context.getBean(AgentFactory.class).create());

            assertThat(result.isError()).isTrue();
            assertThat(text(result)).contains("not allowed");
            assertThat(log.entries()).containsExactly("allow", "block");
        });
    }

    @Test
    void laterAfterHooksSeeWhatEarlierOnesChanged() {
        runner.withUserConfiguration(AfterHooks.class).run(context -> {
            ToolResultMessage result = runTool(context.getBean(AgentFactory.class).create());

            assertThat(result.isError()).isTrue();
            assertThat(text(result)).isEqualTo("echoed+first+second");
        });
    }

    @Test
    void withoutHooksTheToolRunsAndItsResultIsKept() {
        runner.run(context -> {
            ToolResultMessage result = runTool(context.getBean(AgentFactory.class).create());

            assertThat(result.isError()).isFalse();
            assertThat(text(result)).isEqualTo("echoed");
            assertThat(log.entries()).containsExactly("tool");
        });
    }

    @Test
    void customizingAnAgentChangesOnlyThatAgent() {
        runner.withUserConfiguration(BeforeHooks.class).run(context -> {
            AgentFactory factory = context.getBean(AgentFactory.class);

            Agent custom = factory.create(options -> options
                    .systemPrompt("for one user")
                    .tools(List.of(new EchoTool("echo", log), new EchoTool("extra", log))));
            Agent shared = factory.create();

            assertThat(custom.state().systemPrompt()).isEqualTo("for one user");
            assertThat(custom.state().tools()).extracting(AgentTool::name).containsExactly("echo", "extra");
            assertThat(custom.state().model()).isEqualTo(FauxProvider.SCRIPTED);
            assertThat(custom.state().thinking()).isEqualTo(ThinkingLevel.OFF);
            assertThat(shared.state().systemPrompt()).isEqualTo("shared");
            assertThat(shared.state().tools()).extracting(AgentTool::name).containsExactly("echo");
            // What was not customized still applies, the hooks included.
            assertThat(runTool(custom).isError()).isTrue();
        });
    }

    private static PijiAi scriptedAi() {
        var faux = new FauxProvider().enqueue(
                FauxProvider.reply(StopReason.TOOL_USE,
                        FauxProvider.toolCall("echo", JsonNodeFactory.instance.objectNode())),
                FauxProvider.text("done"));
        return PijiAi.builder().provider(faux).build();
    }

    private static ToolResultMessage runTool(Agent agent) {
        agent.prompt("go").join();
        return agent.state().messages().stream()
                .filter(message -> message instanceof LlmMessage(ToolResultMessage result))
                .map(message -> (ToolResultMessage) ((LlmMessage) message).message())
                .findFirst()
                .orElseThrow();
    }

    private static String text(ToolResultMessage result) {
        return ((TextContent) result.content().getFirst()).text();
    }

    @Configuration(proxyBeanMethods = false)
    static class BeforeHooks {
        @Bean
        @Order(3)
        BeforeToolCall neverAsked(CallLog log) {
            return hook(log, "never asked", BeforeToolCall.Decision.ALLOW);
        }

        @Bean
        @Order(2)
        BeforeToolCall block(CallLog log) {
            return hook(log, "block", new BeforeToolCall.Decision.Block("not allowed"));
        }

        @Bean
        @Order(1)
        BeforeToolCall allow(CallLog log) {
            return hook(log, "allow", BeforeToolCall.Decision.ALLOW);
        }

        private static BeforeToolCall hook(CallLog log, String name, BeforeToolCall.Decision decision) {
            return call -> {
                log.entries().add(name);
                return decision;
            };
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class AfterHooks {
        @Bean
        @Order(3)
        AfterToolCall keep() {
            return AfterToolCall.KEEP;
        }

        @Bean
        @Order(2)
        AfterToolCall second() {
            return call -> append(call, "+second", null);
        }

        @Bean
        @Order(1)
        AfterToolCall first() {
            return call -> append(call, "+first", true);
        }

        private static AfterToolCall.Replacement append(AfterToolCall.Call call, String suffix, Boolean isError) {
            return new AfterToolCall.Replacement(
                    List.of(new TextContent(call.result().text() + suffix)), null, isError);
        }
    }

    /** Which hooks and tools ran. */
    private record CallLog(List<String> entries) {}

    private record EchoTool(String name, CallLog log) implements AgentTool {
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
            log.entries().add("tool");
            return ToolResult.text("echoed");
        }
    }
}

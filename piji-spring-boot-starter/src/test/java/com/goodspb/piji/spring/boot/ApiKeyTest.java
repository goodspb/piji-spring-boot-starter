package com.goodspb.piji.spring.boot;

import static org.assertj.core.api.Assertions.assertThat;

import com.goodspb.piji.ai.AssistantMessage;
import com.goodspb.piji.ai.Context;
import com.goodspb.piji.ai.Model;
import com.goodspb.piji.ai.ModelRegistry;
import com.goodspb.piji.ai.PijiAi;
import com.goodspb.piji.ai.StopReason;
import com.goodspb.piji.ai.UserMessage;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Sends requests to a local server that answers like Anthropic. The build sets ANTHROPIC_API_KEY. */
class ApiKeyTest {

    private static final String REPLY = """
            event: message_start
            data: {"type":"message_start","message":{"id":"m","usage":{"input_tokens":1,"output_tokens":1}}}

            event: content_block_start
            data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hi"}}

            event: content_block_stop
            data: {"type":"content_block_stop","index":0}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":1}}

            event: message_stop
            data: {"type":"message_stop"}

            """;

    private final BlockingQueue<String> keys = new LinkedBlockingQueue<>();
    private HttpServer server;
    private ApplicationContextRunner runner;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            keys.add(String.valueOf(exchange.getRequestHeaders().getFirst("x-api-key")));
            exchange.getRequestBody().readAllBytes();
            byte[] body = REPLY.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        Model model = ModelRegistry.builtIn().find("anthropic/claude-sonnet-5-5").orElseThrow()
                .withBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PijiAutoConfiguration.class))
                .withBean(Model.class, () -> model);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void theConfiguredKeyWinsOverTheEnvironment() {
        runner.withPropertyValues("piji.api-key=key-from-properties").run(context -> {
            AssistantMessage reply = context.getBean(PijiAi.class).complete(context.getBean(Model.class),
                    Context.of(null, List.of(), List.of(UserMessage.of("Hello"))));
            assertThat(reply.stopReason()).as(reply.toString()).isEqualTo(StopReason.STOP);
            context.getBean(AgentFactory.class).create().prompt("Hello").join();
            assertThat(keys).containsExactly("key-from-properties", "key-from-properties");
        });
    }

    @Test
    void theEnvironmentIsUsedWithoutAConfiguredKey() {
        runner.withPropertyValues("piji.api-key=").run(context -> {
            context.getBean(AgentFactory.class).create().prompt("Hello").join();
            assertThat(keys).containsExactly("key-from-env");
        });
    }

    @Test
    void theConfiguredKeyIsNotSentToOtherProviders() {
        var env = PijiAutoConfiguration.environment("anthropic", "secret", name -> "env:" + name);
        assertThat(env.apply("ANTHROPIC_API_KEY")).isEqualTo("secret");
        assertThat(env.apply("OPENAI_API_KEY")).isEqualTo("env:OPENAI_API_KEY");
    }
}

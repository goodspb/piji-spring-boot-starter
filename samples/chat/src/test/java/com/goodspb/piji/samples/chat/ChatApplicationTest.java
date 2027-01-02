package com.goodspb.piji.samples.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.goodspb.piji.agent.LlmMessage;
import com.goodspb.piji.ai.UserMessage;
import com.goodspb.piji.session.SessionAgent;
import com.goodspb.piji.spring.boot.SessionAgentFactory;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Timeout(value = 30, unit = TimeUnit.SECONDS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:chat;DB_CLOSE_DELAY=-1")
class ChatApplicationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Streams for about a minute, so a test that ends sooner saw the run stop early. */
    private static final String LONG_TEXT = "x".repeat(24_000);

    private final HttpClient client = HttpClient.newHttpClient();

    @Autowired
    private Environment environment;

    private record Event(String name, JsonNode data) {}

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-12-22T06:30:00Z"), ZoneOffset.UTC);
        }
    }

    @Test
    void streamsTheToolCallAndTheReply() throws Exception {
        HttpResponse<InputStream> response = message(newSession(), "What time is it in Asia/Tokyo?");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/event-stream");
        List<Event> events = events(response.body());
        assertThat(events).extracting(Event::name).startsWith("tool_start", "tool_end", "text_delta").endsWith("done");
        assertThat(events.getFirst().data().path("name").asString()).isEqualTo("current_time");
        assertThat(events.getFirst().data().path("args").path("timezone").asString()).isEqualTo("Asia/Tokyo");
        String time = "2026-12-22 15:30:00 (Asia/Tokyo)";
        assertThat(events.get(1).data().path("text").asString()).isEqualTo(time);
        assertThat(events.get(1).data().path("error").asBoolean()).isFalse();
        assertThat(text(events)).isEqualTo("(offline demo) It is " + time + ".");
        assertThat(events.getLast().data().path("stopReason").asString()).isEqualTo("stop");
    }

    @Test
    void aSessionTakesOneMessageAfterAnother() throws Exception {
        String id = newSession();

        assertThat(text(events(message(id, "hello").body()))).isEqualTo("(offline demo) You said: hello");
        assertThat(text(events(message(id, "again").body()))).isEqualTo("(offline demo) You said: again");
    }

    /** Another application on the same database, as after a restart or behind a load balancer. */
    @Test
    void anotherApplicationGoesOnWithTheConversation() throws Exception {
        String id = newSession();
        events(message(id, "hello").body());

        try (var other = new SpringApplicationBuilder(ChatApplication.class).run("--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:chat;DB_CLOSE_DELAY=-1")) {
            SessionAgent agent = other.getBean(SessionAgentFactory.class).open(id);
            agent.prompt("again").join();
            assertThat(agent.state().messages()).filteredOn(m -> m instanceof LlmMessage(UserMessage user)).hasSize(2);
        }

        JsonNode history = JSON.readTree(send("GET", "/sessions/" + id + "/messages", "").body());
        assertThat(history.valueStream().map(message -> message.path("role").asString() + ": "
                + message.path("text").asString())).containsExactly(
                "user: hello", "assistant: (offline demo) You said: hello",
                "user: again", "assistant: (offline demo) You said: again");
    }

    @Test
    void deletingASessionEndsItsRun() throws Exception {
        String id = newSession();
        HttpResponse<InputStream> running = message(id, LONG_TEXT);

        assertThat(send("DELETE", "/sessions/" + id, "").statusCode()).isEqualTo(204);

        assertThat(events(running.body()).getLast().name()).isEqualTo("done");
        assertThat(send("GET", "/sessions/" + id + "/messages", "").statusCode()).isEqualTo(404);
    }

    @Test
    void aBusySessionRefusesAnotherMessageAndAnAbortEndsTheRun() throws Exception {
        String id = newSession();
        HttpResponse<InputStream> running = message(id, LONG_TEXT);

        assertThat(message(id, "more").statusCode()).isEqualTo(409);
        assertThat(send("POST", "/sessions/" + id + "/abort", "").statusCode()).isEqualTo(204);

        Event last = events(running.body()).getLast();
        assertThat(last.name()).isEqualTo("done");
        assertThat(last.data().path("stopReason").asString()).isEqualTo("aborted");
        assertThat(message(id, "next").statusCode()).isEqualTo(200);
    }

    @Test
    void aClientThatLeavesEndsTheRun() throws Exception {
        String id = newSession();
        message(id, LONG_TEXT).body().close();

        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        int status;
        do {
            Thread.sleep(100);
            status = message(id, "hello").statusCode();
        } while (status == 409 && Instant.now().isBefore(deadline));
        assertThat(status).isEqualTo(200);
    }

    @Test
    void badRequestsAreRefused() throws Exception {
        String id = newSession();

        assertThat(message("nope", "hi").statusCode()).isEqualTo(404);
        assertThat(message(id, " ").statusCode()).isEqualTo(400);
        assertThat(send("POST", "/sessions/" + id + "/messages", "{}").statusCode()).isEqualTo(400);
        HttpResponse<String> notJson = send("POST", "/sessions/" + id + "/messages", "hi");
        assertThat(notJson.statusCode()).isEqualTo(400);
        assertThat(JSON.readTree(notJson.body()).path("detail").asString()).isNotBlank();
        assertThat(send("DELETE", "/sessions/" + id, "").statusCode()).isEqualTo(204);
        assertThat(message(id, "hi").statusCode()).isEqualTo(404);
    }

    @Test
    void servesTheChatPage() throws Exception {
        HttpResponse<String> page = send("GET", "/", "");

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains("<title>piji chat</title>");
    }

    private HttpRequest request(String method, String path, String body) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:"
                        + environment.getRequiredProperty("local.server.port") + path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        return client.send(request(method, path, body), HttpResponse.BodyHandlers.ofString());
    }

    private String newSession() throws Exception {
        HttpResponse<String> created = send("POST", "/sessions", "");
        assertThat(created.statusCode()).isEqualTo(201);
        return JSON.readTree(created.body()).path("id").asString();
    }

    private HttpResponse<InputStream> message(String id, String text) throws Exception {
        String body = JSON.createObjectNode().put("text", text).toString();
        return client.send(request("POST", "/sessions/" + id + "/messages", body),
                HttpResponse.BodyHandlers.ofInputStream());
    }

    private static List<Event> events(InputStream body) throws Exception {
        var events = new ArrayList<Event>();
        try (var reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8))) {
            String name = "";
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("event:")) {
                    name = line.substring("event:".length()).strip();
                } else if (line.startsWith("data:")) {
                    events.add(new Event(name, JSON.readTree(line.substring("data:".length()))));
                }
            }
        }
        return events;
    }

    private static String text(List<Event> events) {
        var text = new StringBuilder();
        events.stream().filter(event -> event.name().equals("text_delta"))
                .forEach(event -> text.append(event.data().path("delta").asString()));
        return text.toString();
    }
}

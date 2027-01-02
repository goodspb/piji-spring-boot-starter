package com.goodspb.piji.samples.chat;

import com.goodspb.piji.agent.LlmMessage;
import com.goodspb.piji.ai.AssistantMessage;
import com.goodspb.piji.ai.TextContent;
import com.goodspb.piji.ai.UserMessage;
import com.goodspb.piji.session.Session;
import com.goodspb.piji.session.SessionAgent;
import com.goodspb.piji.session.SessionEntry;
import com.goodspb.piji.spring.boot.SessionAgentFactory;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * The conversations, in the database. An agent exists only while it answers a message, and the next message opens
 * the conversation again, so nothing is lost when the application stops.
 */
@Component
class ChatSessions {

    /** A message as the page shows it. */
    record ChatMessage(String role, String text) {}

    private final SessionAgentFactory agents;
    private final JdbcSessionStore store;
    private final Map<String, SessionAgent> running = new ConcurrentHashMap<>();

    ChatSessions(SessionAgentFactory agents, JdbcSessionStore store) {
        this.agents = agents;
        this.store = store;
    }

    /** Starts a conversation and returns its id. */
    String create() {
        String id = UUID.randomUUID().toString();
        agents.open(id);
        return id;
    }

    boolean exists(String id) {
        return !store.load(id).isEmpty();
    }

    /** Opens a conversation to answer a message, unless it is answering one already. Call {@link #end} after it. */
    Optional<SessionAgent> begin(String id) {
        var opened = new AtomicReference<SessionAgent>();
        running.computeIfAbsent(id, key -> {
            opened.set(agents.open(key));
            return opened.get();
        });
        return Optional.ofNullable(opened.get());
    }

    void end(String id) {
        running.remove(id);
    }

    void abort(String id) {
        SessionAgent agent = running.get(id);
        if (agent != null) {
            agent.abort();
        }
    }

    /** Deletes a conversation, ending its run first if one is going. */
    void delete(String id) {
        SessionAgent agent = running.get(id);
        if (agent != null) {
            agent.abort();
            agent.waitForIdle();
        }
        store.delete(id);
    }

    /** What was said, including what the model only sees as a summary by now. */
    List<ChatMessage> history(String id) {
        return Session.open(store, id).branchPath().stream().flatMap(ChatSessions::message).toList();
    }

    private static Stream<ChatMessage> message(SessionEntry entry) {
        if (!(entry instanceof SessionEntry.MessageEntry stored) || !(stored.message() instanceof LlmMessage message)) {
            return Stream.empty();
        }
        ChatMessage shown = switch (message.message()) {
            case UserMessage user -> new ChatMessage("user", user.content().stream()
                    .filter(TextContent.class::isInstance)
                    .map(block -> ((TextContent) block).text())
                    .collect(Collectors.joining()));
            case AssistantMessage assistant -> new ChatMessage("assistant", assistant.text());
            default -> new ChatMessage("", "");
        };
        return shown.text().isEmpty() ? Stream.empty() : Stream.of(shown);
    }
}

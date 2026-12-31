package com.goodspb.piji.samples.chat;

import com.goodspb.piji.agent.Agent;
import com.goodspb.piji.spring.boot.AgentFactory;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;

/** The conversations, in memory, each with its own {@link Agent}. They are lost when the application stops. */
@Component
class ChatSessions {

    /** How many conversations may exist at once. */
    static final int LIMIT = 100;

    /** A conversation. {@code busy} is set while a request streams one of its runs. */
    record ChatSession(String id, Agent agent, AtomicBoolean busy) {}

    private final AgentFactory agents;
    private final Map<String, ChatSession> sessions = new ConcurrentHashMap<>();

    ChatSessions(AgentFactory agents) {
        this.agents = agents;
    }

    /** Starts a conversation, unless there are already {@link #LIMIT} of them. */
    synchronized Optional<ChatSession> create() {
        if (sessions.size() >= LIMIT) {
            return Optional.empty();
        }
        var session = new ChatSession(UUID.randomUUID().toString(), agents.create(), new AtomicBoolean());
        sessions.put(session.id(), session);
        return Optional.of(session);
    }

    Optional<ChatSession> find(String id) {
        return Optional.ofNullable(sessions.get(id));
    }

    /** Ends a conversation, aborting its run if one is going. */
    void delete(String id) {
        ChatSession session = sessions.remove(id);
        if (session != null) {
            session.agent().abort();
        }
    }
}

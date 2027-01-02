package com.goodspb.piji.spring.boot;

import com.goodspb.piji.agent.AgentOptions;
import com.goodspb.piji.session.SessionAgent;
import com.goodspb.piji.session.SessionAgentOptions;
import com.goodspb.piji.session.SessionException;
import java.util.function.Consumer;

/**
 * Makes agents whose conversations are kept in the application's {@link com.goodspb.piji.session.SessionStore}, so
 * they can go on after a restart or in another instance. An agent holds one conversation: open it when a message
 * arrives, and drop it after the run or keep it while the conversation is active.
 *
 * <p>Any id opens a conversation, so check that the user may read it first.
 */
@FunctionalInterface
public interface SessionAgentFactory {

    /**
     * Opens a conversation, new or continued, with its own options.
     *
     * @param sessionId the conversation
     * @param agent changes the agent's options, which start as the application's, such as a system prompt or tools
     *     for the current user; setting the tools replaces the application's tools
     * @param session changes how the conversation is kept, such as a system prompt in sections or the summary of
     *     a long conversation
     * @return the agent
     * @throws SessionException if the conversation cannot be read or started
     */
    SessionAgent open(
            String sessionId, Consumer<AgentOptions.Builder> agent, Consumer<SessionAgentOptions.Builder> session);

    /**
     * Opens a conversation, new or continued, with its own agent options.
     *
     * @param sessionId the conversation
     * @param agent changes the agent's options, which start as the application's
     * @return the agent
     * @throws SessionException if the conversation cannot be read or started
     */
    default SessionAgent open(String sessionId, Consumer<AgentOptions.Builder> agent) {
        return open(sessionId, agent, session -> {});
    }

    /**
     * Opens a conversation, new or continued, with the application's options.
     *
     * @param sessionId the conversation
     * @return the agent
     * @throws SessionException if the conversation cannot be read or started
     */
    default SessionAgent open(String sessionId) {
        return open(sessionId, agent -> {});
    }
}

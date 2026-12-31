package com.goodspb.piji.spring.boot;

import com.goodspb.piji.agent.Agent;

/**
 * Makes agents from the application's configuration. An {@link Agent} holds one conversation, so create one per
 * conversation instead of sharing it as a bean.
 */
@FunctionalInterface
public interface AgentFactory {

    /**
     * Creates an agent with an empty conversation.
     *
     * @return the new agent
     */
    Agent create();
}

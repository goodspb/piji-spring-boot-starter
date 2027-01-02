package com.goodspb.piji.spring.boot;

import com.goodspb.piji.agent.Agent;
import com.goodspb.piji.agent.AgentOptions;
import java.util.function.Consumer;

/**
 * Makes agents from the application's configuration. An {@link Agent} holds one conversation, so create one per
 * conversation instead of sharing it as a bean.
 */
@FunctionalInterface
public interface AgentFactory {

    /**
     * Creates an agent with an empty conversation and its own options, such as a system prompt or tools for the
     * current user. Other agents are not affected.
     *
     * @param customizer changes the options, which start as the application's; setting the tools replaces the
     *     application's tools
     * @return the new agent
     */
    Agent create(Consumer<AgentOptions.Builder> customizer);

    /**
     * Creates an agent with an empty conversation and the application's options.
     *
     * @return the new agent
     */
    default Agent create() {
        return create(options -> {});
    }
}

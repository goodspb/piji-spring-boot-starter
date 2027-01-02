package com.goodspb.piji.spring.boot;

import com.goodspb.piji.agent.AgentOptions;
import com.goodspb.piji.session.Session;
import com.goodspb.piji.session.SessionAgent;
import com.goodspb.piji.session.SessionAgentOptions;
import com.goodspb.piji.session.SessionStore;
import com.goodspb.piji.session.compaction.CompactionDetails;
import com.goodspb.piji.session.compaction.CompactionPrompts;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Configures agents whose conversations are stored. It needs a model and the application's {@link SessionStore};
 * without one, nothing is stored and there is no {@link SessionAgentFactory}.
 */
@AutoConfiguration(after = PijiAutoConfiguration.class)
@ConditionalOnBean({AgentOptions.class, SessionStore.class})
@EnableConfigurationProperties(PijiCompactionProperties.class)
public class PijiSessionAutoConfiguration {

    /** Creates the configuration. */
    public PijiSessionAutoConfiguration() {}

    /**
     * The factory applications inject to open conversations.
     *
     * @param agentOptions the options of every agent
     * @param store where the conversations are kept
     * @param compaction when conversations are summarized
     * @param prompts what the model is asked for a summary, if the application defines it
     * @param details what else a summary holds, if the application defines it
     * @return the factory
     */
    @Bean
    @ConditionalOnMissingBean
    public SessionAgentFactory pijiSessionAgentFactory(
            AgentOptions agentOptions,
            SessionStore store,
            PijiCompactionProperties compaction,
            ObjectProvider<CompactionPrompts> prompts,
            ObjectProvider<CompactionDetails> details) {
        return (sessionId, agent, session) -> {
            AgentOptions.Builder agentBuilder = agentOptions.toBuilder();
            agent.accept(agentBuilder);
            SessionAgentOptions.Builder builder = SessionAgentOptions
                    .builder(agentBuilder.build(), Session.open(store, sessionId))
                    .compaction(compaction.settings());
            prompts.ifAvailable(builder::compactionPrompts);
            details.ifAvailable(builder::compactionDetails);
            session.accept(builder);
            return SessionAgent.create(builder.build());
        };
    }
}

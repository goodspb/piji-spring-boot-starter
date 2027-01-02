package com.goodspb.piji.spring.boot;

import com.goodspb.piji.agent.AfterToolCall;
import com.goodspb.piji.agent.Agent;
import com.goodspb.piji.agent.AgentOptions;
import com.goodspb.piji.agent.AgentTool;
import com.goodspb.piji.agent.BeforeToolCall;
import com.goodspb.piji.ai.Model;
import com.goodspb.piji.ai.ModelRegistry;
import com.goodspb.piji.ai.PijiAi;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Configures piji. Every bean backs off when the application defines its own. The agent beans need a model, from
 * {@code piji.model} or a {@link Model} bean; without one, only the client and the model registry are configured.
 */
@AutoConfiguration
@EnableConfigurationProperties(PijiProperties.class)
public class PijiAutoConfiguration {

    /** Creates the configuration. */
    public PijiAutoConfiguration() {}

    /**
     * The models {@code piji.model} can name.
     *
     * @return the built-in models
     */
    @Bean
    @ConditionalOnMissingBean
    public ModelRegistry pijiModelRegistry() {
        return ModelRegistry.builtIn();
    }

    /**
     * The model named by {@code piji.model}.
     *
     * @param registry the known models
     * @param properties the configuration
     * @return the model
     * @throws IllegalStateException if the registry does not have the model
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty("piji.model")
    public Model pijiModel(ModelRegistry registry, PijiProperties properties) {
        String reference = String.valueOf(properties.model());
        return registry.find(reference).orElseThrow(() -> new IllegalStateException("Unknown model in piji.model: "
                + reference + ". Use provider/id, or define a ModelRegistry or Model bean for a custom model."));
    }

    /**
     * The LLM client, with the built-in providers.
     *
     * @param properties the configuration
     * @param model the model, whose provider {@code piji.api-key} belongs to
     * @return the client
     */
    @Bean
    @ConditionalOnMissingBean
    public PijiAi pijiAi(PijiProperties properties, ObjectProvider<Model> model) {
        PijiAi.Builder builder = PijiAi.builder().builtIns();
        String apiKey = properties.apiKey();
        Model configured = model.getIfUnique();
        if (apiKey != null && !apiKey.isBlank() && configured != null) {
            builder.environment(environment(configured.provider(), apiKey, System::getenv));
        }
        return builder.build();
    }

    /**
     * The options every agent starts with. They include all {@link AgentTool}, {@link BeforeToolCall} and
     * {@link AfterToolCall} beans, in {@code @Order} order. Agents share these beans, so they must be safe for
     * concurrent use.
     *
     * @param model the model
     * @param ai the client
     * @param properties the configuration
     * @param tools the application's tools
     * @param beforeToolCall the hooks that may block a tool call; the first to block wins
     * @param afterToolCall the hooks that may change a tool's result, each seeing the changes before it
     * @return the options
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(Model.class)
    public AgentOptions pijiAgentOptions(
            Model model,
            PijiAi ai,
            PijiProperties properties,
            ObjectProvider<AgentTool> tools,
            ObjectProvider<BeforeToolCall> beforeToolCall,
            ObjectProvider<AfterToolCall> afterToolCall) {
        return AgentOptions.builder(model)
                .ai(ai)
                .systemPrompt(properties.systemPrompt())
                .thinking(properties.thinking())
                .tools(tools.orderedStream().toList())
                .beforeToolCall(ToolHooks.before(beforeToolCall.orderedStream().toList()))
                .afterToolCall(ToolHooks.after(afterToolCall.orderedStream().toList()))
                .build();
    }

    /**
     * The factory applications inject to start conversations.
     *
     * @param options the options of every agent
     * @return the factory
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(AgentOptions.class)
    public AgentFactory pijiAgentFactory(AgentOptions options) {
        return customizer -> {
            AgentOptions.Builder builder = options.toBuilder();
            customizer.accept(builder);
            return new Agent(builder.build());
        };
    }

    /**
     * Overlays the configured key on the provider's environment variable. A client asks the environment before its
     * key resolver, so a resolver could not make the property win.
     */
    static UnaryOperator<@Nullable String> environment(
            String provider, String apiKey, UnaryOperator<@Nullable String> env) {
        String variable = PijiAi.apiKeyEnvVar(provider);
        return name -> variable.equals(name) ? apiKey : env.apply(name);
    }
}

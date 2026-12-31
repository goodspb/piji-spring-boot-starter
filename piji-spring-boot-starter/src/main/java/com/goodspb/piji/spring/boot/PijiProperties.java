package com.goodspb.piji.spring.boot;

import com.goodspb.piji.ai.ThinkingLevel;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The {@code piji.*} configuration properties.
 *
 * @param model the model as provider/id, such as anthropic/claude-sonnet-5-5
 * @param apiKey the API key of the model's provider; wins over the provider's environment variable
 * @param systemPrompt the system prompt of every agent
 * @param thinking how much reasoning to request
 */
@ConfigurationProperties("piji")
public record PijiProperties(
        @Nullable String model,
        @Nullable String apiKey,
        @Nullable String systemPrompt,
        @DefaultValue("off") ThinkingLevel thinking) {

    /** Describes the properties without revealing the API key. */
    @Override
    public String toString() {
        return "PijiProperties[model=" + model + ", apiKey=" + (apiKey == null ? "null" : "******")
                + ", systemPrompt=" + systemPrompt + ", thinking=" + thinking + "]";
    }
}

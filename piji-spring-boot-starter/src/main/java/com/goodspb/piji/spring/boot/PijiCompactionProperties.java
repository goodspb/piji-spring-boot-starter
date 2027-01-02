package com.goodspb.piji.spring.boot;

import com.goodspb.piji.session.compaction.CompactionSettings;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The {@code piji.compaction.*} configuration properties: when a long stored conversation is summarized.
 *
 * @param enabled whether conversations are summarized automatically
 * @param reserveTokens the room left free in the model's context window; a conversation is summarized once it grows
 *     past the window minus this
 * @param keepRecentTokens about how many tokens of the newest messages are kept as they are
 */
@ConfigurationProperties("piji.compaction")
public record PijiCompactionProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("16384") int reserveTokens,
        @DefaultValue("20000") int keepRecentTokens) {

    CompactionSettings settings() {
        return new CompactionSettings(enabled, reserveTokens, keepRecentTokens);
    }
}

package com.goodspb.piji.samples.chat;

import com.goodspb.piji.ai.AssistantMessage;
import com.goodspb.piji.ai.Context;
import com.goodspb.piji.ai.Message;
import com.goodspb.piji.ai.Model;
import com.goodspb.piji.ai.PijiAi;
import com.goodspb.piji.ai.StopReason;
import com.goodspb.piji.ai.TextContent;
import com.goodspb.piji.ai.ToolResultMessage;
import com.goodspb.piji.ai.UserContent;
import com.goodspb.piji.ai.UserMessage;
import com.goodspb.piji.ai.provider.FauxProvider;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * A scripted model, for trying the sample without an API key; an application would not have this. It is used
 * until {@code piji.model} is set. A message that mentions the time makes it call the time tool, any other is
 * echoed.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "piji.model", havingValue = "offline", matchIfMissing = true)
class OfflineModelConfiguration {

    private static final Pattern ZONE = Pattern.compile("\\b[A-Z][a-z]+/[A-Z][A-Za-z_]+\\b");
    /** Slow enough to watch the reply stream. */
    private static final Duration CHUNK_DELAY = Duration.ofMillis(40);

    @Bean
    Model offlineModel() {
        return FauxProvider.SCRIPTED;
    }

    @Bean
    PijiAi offlineAi() {
        var faux = new FauxProvider(new FauxProvider.Options(3, 5, 0, CHUNK_DELAY));
        return PijiAi.builder().provider(faux.enqueue(step(faux))).build();
    }

    /** One reply, which queues the next so the queue never runs dry. */
    private static FauxProvider.Response step(FauxProvider faux) {
        return (context, model) -> {
            faux.enqueue(step(faux));
            return reply(context);
        };
    }

    private static AssistantMessage reply(Context context) {
        Message last = context.messages().getLast();
        if (last instanceof ToolResultMessage result) {
            String output = text(result.content());
            return FauxProvider.text("(offline demo) " + (result.isError() ? output : "It is " + output + "."));
        }
        String asked = last instanceof UserMessage user ? text(user.content()) : "";
        if (!asked.toLowerCase(Locale.ROOT).contains("time")) {
            return FauxProvider.text("(offline demo) You said: " + asked);
        }
        ObjectNode args = JsonNodeFactory.instance.objectNode();
        Matcher zone = ZONE.matcher(asked);
        if (zone.find()) {
            args.put("timezone", zone.group());
        }
        return FauxProvider.reply(StopReason.TOOL_USE, FauxProvider.toolCall(CurrentTimeTool.NAME, args));
    }

    private static String text(List<UserContent> content) {
        return content.stream()
                .filter(TextContent.class::isInstance)
                .map(block -> ((TextContent) block).text())
                .collect(Collectors.joining());
    }
}

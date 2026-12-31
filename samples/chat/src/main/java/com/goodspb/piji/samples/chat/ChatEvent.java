package com.goodspb.piji.samples.chat;

import com.goodspb.piji.agent.AgentEvent;
import com.goodspb.piji.agent.AgentMessage;
import com.goodspb.piji.agent.LlmMessage;
import com.goodspb.piji.ai.AssistantEvent;
import com.goodspb.piji.ai.AssistantMessage;
import com.goodspb.piji.ai.StopReason;
import java.util.List;
import java.util.Locale;
import tools.jackson.databind.JsonNode;

/** What the chat page is told about a run. Every run ends with one {@link Done}. */
sealed interface ChatEvent {

    record TextDelta(String delta) implements ChatEvent {}

    record ThinkingDelta(String delta) implements ChatEvent {}

    record ToolStart(String id, String name, JsonNode args) implements ChatEvent {}

    record ToolEnd(String id, String name, boolean error, String text) implements ChatEvent {}

    record Failed(String message) implements ChatEvent {}

    record Done(String stopReason) implements ChatEvent {}

    /** The name of the server-sent event. */
    default String event() {
        return switch (this) {
            case TextDelta e -> "text_delta";
            case ThinkingDelta e -> "thinking_delta";
            case ToolStart e -> "tool_start";
            case ToolEnd e -> "tool_end";
            case Failed e -> "error";
            case Done e -> "done";
        };
    }

    /** Picks what the page needs from an agent event; often nothing. */
    static List<ChatEvent> from(AgentEvent event) {
        return switch (event) {
            case AgentEvent.MessageUpdate update -> switch (update.assistantEvent()) {
                case AssistantEvent.TextDelta text -> List.of(new TextDelta(text.delta()));
                case AssistantEvent.ThinkingDelta thinking -> List.of(new ThinkingDelta(thinking.delta()));
                default -> List.of();
            };
            case AgentEvent.ToolExecutionStart start ->
                    List.of(new ToolStart(start.toolCallId(), start.toolName(), start.args()));
            case AgentEvent.ToolExecutionEnd end ->
                    List.of(new ToolEnd(end.toolCallId(), end.toolName(), end.isError(), end.result().text()));
            case AgentEvent.AgentEnd end -> finish(end.newMessages());
            default -> List.of();
        };
    }

    /** The end of a run that failed outside the model's reply. */
    static List<ChatEvent> failure(String message) {
        return List.of(new Failed(message), new Done("error"));
    }

    private static List<ChatEvent> finish(List<AgentMessage> messages) {
        if (messages.isEmpty() || !(messages.getLast() instanceof LlmMessage(AssistantMessage reply))) {
            return List.of(new Done("stop"));
        }
        if (reply.stopReason() == StopReason.ERROR) {
            return failure(String.valueOf(reply.errorMessage()));
        }
        return List.of(new Done(reply.stopReason().name().toLowerCase(Locale.ROOT)));
    }
}

package com.goodspb.piji.samples.chat;

import com.goodspb.piji.agent.AgentTool;
import com.goodspb.piji.agent.ToolContext;
import com.goodspb.piji.agent.ToolResult;
import com.goodspb.piji.ai.schema.Schema;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Tells the time. Being a bean is all it takes for the starter to give it to every agent. */
@Component
class CurrentTimeTool implements AgentTool {

    static final String NAME = "current_time";

    private static final JsonNode PARAMETERS = Schema.object()
            .prop("timezone", Schema.string().desc("An IANA time zone such as Asia/Tokyo"))
            .build();
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Clock clock;

    CurrentTimeTool(Clock clock) {
        this.clock = clock;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String label() {
        return "Current time";
    }

    @Override
    public String description() {
        return "Get the current date and time in a time zone.";
    }

    @Override
    public JsonNode parameters() {
        return PARAMETERS;
    }

    @Override
    public ToolResult execute(String toolCallId, JsonNode args, ToolContext ctx) {
        String name = args.path("timezone").asString("UTC").strip();
        try {
            ZoneId zone = ZoneId.of(name);
            return ToolResult.text(FORMAT.format(ZonedDateTime.now(clock.withZone(zone))) + " (" + zone.getId() + ")");
        } catch (DateTimeException e) {
            return ToolResult.error("Unknown time zone: " + name + ". Use an IANA name such as Europe/Paris.");
        }
    }
}

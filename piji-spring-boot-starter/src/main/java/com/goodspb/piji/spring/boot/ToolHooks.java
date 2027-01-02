package com.goodspb.piji.spring.boot;

import com.goodspb.piji.agent.AfterToolCall;
import com.goodspb.piji.agent.BeforeToolCall;
import com.goodspb.piji.agent.ToolResult;
import java.util.List;

/** Combines the application's tool hooks, as piji takes one of each kind. */
final class ToolHooks {

    private ToolHooks() {}

    /** Asks each hook in turn until one blocks the call. */
    static BeforeToolCall before(List<BeforeToolCall> hooks) {
        return call -> {
            for (BeforeToolCall hook : hooks) {
                if (hook.decide(call) instanceof BeforeToolCall.Decision.Block block) {
                    return block;
                }
            }
            return BeforeToolCall.Decision.ALLOW;
        };
    }

    /** Lets each hook change the result in turn; a hook sees what the ones before it changed. */
    static AfterToolCall after(List<AfterToolCall> hooks) {
        return call -> {
            ToolResult result = call.result();
            for (AfterToolCall hook : hooks) {
                AfterToolCall.Replacement change = hook.after(new AfterToolCall.Call(
                        call.assistantMessage(), call.toolCall(), call.args(), result, call.context()));
                if (change != null) {
                    result = change.applyTo(result);
                }
            }
            return result == call.result() ? null
                    : new AfterToolCall.Replacement(result.content(), result.details(), result.isError());
        };
    }
}

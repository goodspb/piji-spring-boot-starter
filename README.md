# piji-spring-boot-starter

A Spring Boot starter for [piji](https://github.com/goodspb/piji), a Java agent toolkit.

> **Status:** experimental. Expect breaking changes before 1.0. Needs Java 21 and Spring Boot 4.

## Install

With Gradle:

```kotlin
dependencies {
    implementation("com.goodspb:piji-spring-boot-starter:0.1.0")
}
```

With Maven:

```xml
<dependency>
  <groupId>com.goodspb</groupId>
  <artifactId>piji-spring-boot-starter</artifactId>
  <version>0.1.0</version>
</dependency>
```

## Use

```yaml
piji:
  model: anthropic/claude-sonnet-5-5
  system-prompt: You are a helpful assistant.
```

The model can come from any provider piji supports. Set the key in that provider's environment variable, or in
`piji.api-key`, which wins:

| Provider | Example model | Environment variable |
|---|---|---|
| Anthropic | `anthropic/claude-sonnet-5-5` | `ANTHROPIC_API_KEY` |
| OpenAI | `openai/gpt-6.1-terra` | `OPENAI_API_KEY` |

Then create one agent per conversation:

```java
@Service
class Chat {
    private final AgentFactory agents;

    Chat(AgentFactory agents) {
        this.agents = agents;
    }

    Agent start() {
        return agents.create();
    }
}
```

## Agents

### Tools

A tool is a bean that implements piji's `AgentTool`. Every agent gets all of them, and the model decides when to
call one. piji checks the arguments against `parameters()` before it calls `execute`.

```java
@Component
class OrderLookupTool implements AgentTool {
    private final OrderRepository orders;

    OrderLookupTool(OrderRepository orders) {
        this.orders = orders;
    }

    @Override
    public String name() {
        return "order_lookup";
    }

    @Override
    public String label() {
        return "Order lookup";
    }

    @Override
    public String description() {
        return "Look up the status of an order by its id.";
    }

    @Override
    public JsonNode parameters() {
        return Schema.object()
                .prop("orderId", Schema.string().desc("The order id"))
                .required("orderId")
                .build();
    }

    @Override
    public ToolResult execute(String toolCallId, JsonNode args, ToolContext ctx) {
        return orders.findStatus(args.path("orderId").asString())
                .map(ToolResult::text)
                .orElseGet(() -> ToolResult.error("There is no such order."));
    }
}
```

Agents share the tool and hook beans, so these must be safe for concurrent use.

### Checking tool calls

_Since 0.2.0._ A `BeforeToolCall` bean can block a call. The model sees the reason and can react to it:

```java
@Bean
BeforeToolCall refundLimit() {
    return call -> call.toolCall().name().equals("refund") && call.args().path("amount").asInt() > 100
            ? new BeforeToolCall.Decision.Block("Refunds over 100 need a human.")
            : BeforeToolCall.Decision.ALLOW;
}
```

An `AfterToolCall` bean can change a result before the model sees it, or return `null` to keep it. With several
hooks, they run in `@Order` order: the first to block wins, and each `AfterToolCall` sees the changes before it.

### Options for one conversation

_Since 0.2.0._ `create` takes changes to the options, for example for the current user:

```java
Agent agent = agents.create(options -> options
        .systemPrompt("You are helping " + user.name() + ".")
        .tools(toolsFor(user)));
```

`tools` replaces the tool beans; everything not changed, such as the model and the hooks, stays.

### Running an agent

```java
agent.subscribe(event -> {                   // text as it streams, tool calls, the end of the run, ...
    if (event instanceof AgentEvent.MessageUpdate update
            && update.assistantEvent() instanceof AssistantEvent.TextDelta text) {
        System.out.print(text.delta());
    }
});
CompletableFuture<Void> run = agent.prompt("Where is order 42?");   // runs on its own thread

agent.steer("Only the delivery date.");      // adds a message while it runs
agent.followUp("Now order 43.");             // runs when it would otherwise stop
agent.abort();                               // stops it
```

The agent keeps the conversation, so the next `prompt` continues it. `agent.state().messages()` has the messages,
and `agent.replaceMessages(...)` restores them. The [sample](#sample) streams these events to a browser.

## Stored conversations

_Since 0.2.0._ With an `AgentFactory`, a conversation is gone when the application stops, and it fails once it is
longer than the model's context window. Define a `SessionStore` bean, and a `SessionAgentFactory` keeps conversations
there and summarizes the older part of a long one:

```java
SessionAgent agent = sessions.open(conversationId);   // new, or continued where it stopped
agent.subscribe(event -> { /* as above */ });
agent.prompt("Where is order 42?").join();
```

Every message is stored as soon as it is finished. Open the conversation when a message arrives and drop the agent
after the run; any instance of the application can answer the next message. `open` also takes changes to the
options, as `AgentFactory.create` does. Any id opens a conversation, so check that it belongs to the user first.

If two requests continue the same conversation at once, one of them fails instead of mixing both up. To avoid that,
let only one request per conversation through, as the sample does.

### The store

Where and how conversations are kept is up to you: the starter has no store and no tables of its own. Without a
`SessionStore` bean, there is no `SessionAgentFactory`. A store has two methods:

```java
@Repository
class MySessionStore implements SessionStore {

    /** All entries of a conversation in order, or an empty list if there is none. */
    public List<SessionEntry> load(String sessionId) { ... }

    /** Adds entries at the end, all or none. Throws a SessionException if there are not exactly `position` now. */
    public void append(String sessionId, int position, List<SessionEntry> entries) { ... }
}
```

`SessionEntryCodec.DEFAULT` turns an entry into a line of JSON and back. The check of `position` is what keeps two
requests from mixing up a conversation; a primary key of conversation and position also covers the moment between the
check and the insert.

The sample has a store to copy, for any database with JDBC:
[`JdbcSessionStore`](samples/chat/src/main/java/com/goodspb/piji/samples/chat/JdbcSessionStore.java) and its
[table](samples/chat/src/main/resources/schema.sql). Keep the owner, title and dates of a conversation in a table of
your own.

### Long conversations

A conversation is summarized when it comes within `piji.compaction.reserve-tokens` of the context window. The model
then sees the summary and the recent messages; the store keeps everything. The default summary suits an agent that
works on a task. For a chat, define a `CompactionPrompts` bean with your own instructions, and a `CompactionDetails`
bean for facts that must not get lost. See piji's
[guide to sessions](https://github.com/goodspb/piji/blob/main/docs/sessions.md).

## Properties

| Property | Meaning | Default |
|---|---|---|
| `piji.model` | The model, as `provider/id` | none; without it there is no `AgentFactory` |
| `piji.api-key` | The API key of that model's provider | the provider's environment variable |
| `piji.system-prompt` | The system prompt | none |
| `piji.thinking` | `off`, `minimal`, `low`, `medium`, `high`, `xhigh` or `max` | `off` |
| `piji.compaction.enabled` | Whether long stored conversations are summarized | `true` |
| `piji.compaction.reserve-tokens` | The room left free in the context window | `16384` |
| `piji.compaction.keep-recent-tokens` | How much of the recent conversation is kept as it is | `20000` |

## Beans

Define your own `ModelRegistry`, `Model`, `PijiAi`, `AgentOptions`, `AgentFactory` or
`SessionAgentFactory` bean to replace the default.
Your own `PijiAi` ignores `piji.api-key`, and your own `AgentOptions` ignores the other properties and the tool and
hook beans.

## Sample

[`samples/chat`](samples/chat) is a chat application: a page, stored conversations, streamed replies, a tool and abort.
It starts with a scripted offline model, so it needs no API key:

```sh
./gradlew :samples:chat:bootRun      # then open http://127.0.0.1:8080/
```

Conversations are kept in an H2 file under `samples/chat/build`, so they continue after a restart.

To use a real model, set its key in the environment and name it, for example with OpenAI:

```sh
export OPENAI_API_KEY=...
./gradlew :samples:chat:bootRun --args='--piji.model=openai/gpt-6.1-terra'
```

## Build

`./gradlew check` compiles, tests and checks the Javadoc. Tests never call a real model. To build against a local
clone of piji instead of its release, add `--include-build ../piji`.
See [docs/releasing.md](docs/releasing.md) for releases.

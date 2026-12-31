# piji-spring-boot-starter

A Spring Boot starter for [piji](https://github.com/goodspb/piji), a Java agent toolkit.

> **Status:** experimental and not yet released. Needs Java 21 and Spring Boot 4.

## Use

```yaml
piji:
  model: anthropic/claude-sonnet-5-5
  system-prompt: You are a helpful assistant.
```

Set the key in the provider's environment variable (`ANTHROPIC_API_KEY`), or in `piji.api-key`, which wins.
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

Every `AgentTool` bean is given to the agents, in `@Order` order. Agents share these beans, so tools must be safe
for concurrent use.

## Properties

| Property | Meaning | Default |
|---|---|---|
| `piji.model` | The model, as `provider/id` | none; without it there is no `AgentFactory` |
| `piji.api-key` | The API key of that model's provider | the provider's environment variable |
| `piji.system-prompt` | The system prompt | none |
| `piji.thinking` | `off`, `minimal`, `low`, `medium`, `high`, `xhigh` or `max` | `off` |

## Beans

Define your own `ModelRegistry`, `Model`, `PijiAi`, `AgentOptions` or `AgentFactory` bean to replace the default.
Your own `PijiAi` ignores `piji.api-key`, and your own `AgentOptions` ignores the other properties and the tool
beans.

## Build

`./gradlew check` compiles, tests and checks the Javadoc. Tests never call a real model.

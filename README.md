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

## Sample

[`samples/chat`](samples/chat) is a chat application: a page, conversations, streamed replies, a tool and abort.
It starts with a scripted offline model, so it needs no API key:

```sh
./gradlew :samples:chat:bootRun      # then open http://127.0.0.1:8080/
```

To use a real model, set its key in the environment and name it, for example with OpenAI:

```sh
export OPENAI_API_KEY=...
./gradlew :samples:chat:bootRun --args='--piji.model=openai/gpt-6.1-terra'
```

## Build

`./gradlew check` compiles, tests and checks the Javadoc. Tests never call a real model.
See [docs/releasing.md](docs/releasing.md) for releases.

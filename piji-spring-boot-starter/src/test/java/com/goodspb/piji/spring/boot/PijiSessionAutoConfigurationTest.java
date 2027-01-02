package com.goodspb.piji.spring.boot;

import static org.assertj.core.api.Assertions.assertThat;

import com.goodspb.piji.ai.Context;
import com.goodspb.piji.ai.Model;
import com.goodspb.piji.ai.PijiAi;
import com.goodspb.piji.ai.provider.FauxProvider;
import com.goodspb.piji.session.InMemorySessionStore;
import com.goodspb.piji.session.PromptSections;
import com.goodspb.piji.session.SessionAgent;
import com.goodspb.piji.session.SessionStore;
import com.goodspb.piji.session.compaction.CompactionDetails;
import com.goodspb.piji.session.compaction.CompactionPrompts;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class PijiSessionAutoConfigurationTest {

    private final FauxProvider faux = new FauxProvider();
    private final List<Context> requests = new CopyOnWriteArrayList<>();
    private final ApplicationContextRunner withoutStore = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PijiAutoConfiguration.class, PijiSessionAutoConfiguration.class))
            .withPropertyValues("piji.system-prompt=shared")
            .withBean(Model.class, () -> FauxProvider.SCRIPTED)
            .withBean(PijiAi.class, () -> PijiAi.builder().provider(faux).build());
    private final SessionStore store = new InMemorySessionStore();
    private final ApplicationContextRunner runner = withoutStore.withBean(SessionStore.class, () -> store);

    private void reply(String text) {
        faux.enqueue((context, model) -> {
            requests.add(context);
            return FauxProvider.text(text);
        });
    }

    @Test
    void aConversationGoesOnInAnotherApplication() {
        reply("Hello Ann");
        runner.run(context -> context.getBean(SessionAgentFactory.class).open("chat").prompt("I am Ann").join());
        reply("You are Ann");
        runner.run(context -> {
            SessionAgent agent = context.getBean(SessionAgentFactory.class).open("chat");
            agent.prompt("Who am I?").join();
            assertThat(agent.lastAssistantText()).contains("You are Ann");
            assertThat(agent.systemPrompt()).isEqualTo("shared");
        });
        assertThat(requests.getLast().messages().toString()).contains("I am Ann", "Hello Ann", "Who am I?");
    }

    @Test
    void optionsCanBeChangedForOneConversation() {
        runner.run(context -> {
            SessionAgentFactory factory = context.getBean(SessionAgentFactory.class);
            assertThat(factory.open("one", agent -> agent.systemPrompt("for Ann")).systemPrompt())
                    .isEqualTo("for Ann");
            assertThat(factory.open("two", agent -> {}, session -> session.prompt(PromptSections.of("sections")))
                    .systemPrompt()).isEqualTo("sections");
            assertThat(factory.open("three").systemPrompt()).isEqualTo("shared");
        });
    }

    @Test
    void summarizesWithTheApplicationsSettings() {
        var prompts = new CompactionPrompts("You summarize chats.", "Summarize.", "Update.", "The start.");
        CompactionDetails details = (messages, previous) -> new CompactionDetails.Collected("\n\nfacts", null);
        runner.withPropertyValues("piji.compaction.keep-recent-tokens=50", "piji.compaction.enabled=false")
                .withBean(CompactionPrompts.class, () -> prompts)
                .withBean(CompactionDetails.class, () -> details)
                .run(context -> {
                    SessionAgent agent = context.getBean(SessionAgentFactory.class).open("long");
                    for (String text : List.of("one", "two")) {
                        reply(text);
                        agent.prompt("x".repeat(400)).join();
                    }
                    reply("SUMMARY");

                    assertThat(agent.compact(null).summary()).isEqualTo("SUMMARY\n\nfacts");
                    assertThat(requests.getLast().messages().toString()).contains("You summarize chats.");
                });
    }

    @Test
    void withoutAStoreThereIsNoFactory() {
        withoutStore.run(context -> assertThat(context).hasNotFailed().hasSingleBean(AgentFactory.class)
                .doesNotHaveBean(SessionStore.class).doesNotHaveBean(SessionAgentFactory.class));
    }
}

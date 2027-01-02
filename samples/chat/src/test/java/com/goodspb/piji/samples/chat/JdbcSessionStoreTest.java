package com.goodspb.piji.samples.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.goodspb.piji.agent.AgentMessage;
import com.goodspb.piji.ai.UserMessage;
import com.goodspb.piji.session.Session;
import com.goodspb.piji.session.SessionEntry;
import com.goodspb.piji.session.SessionException;
import com.goodspb.piji.session.SessionStore;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class JdbcSessionStoreTest {

    private final DataSource dataSource = new DriverManagerDataSource("jdbc:h2:mem:store;DB_CLOSE_DELAY=-1");
    private final JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    private final JdbcTransactionManager transactions = new JdbcTransactionManager(dataSource);
    private final JdbcSessionStore store = new JdbcSessionStore(jdbc, transactions);

    @BeforeEach
    void emptyTable() {
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(dataSource);
        jdbc.update("delete from chat_entry");
    }

    private static AgentMessage user(String text) {
        return AgentMessage.of(UserMessage.of(text));
    }

    private static List<String> ids(SessionStore store, String session) {
        return store.load(session).stream().map(SessionEntry::id).toList();
    }

    @Test
    void readsBackWhatWasWritten() {
        assertThat(store.load("a")).isEmpty();
        Session session = Session.open(store, "a");
        // Longer than a short text column, with characters databases may reject or change.
        String text = "中文 😀 'quoted' \\ \n\0" + "x".repeat(100_000);
        session.appendMessage(user(text));
        for (int i = 0; i < 12; i++) {
            session.appendModelChange("faux", "m" + i);
        }

        Session reopened = Session.open(store, "a");
        assertThat(reopened.entries()).extracting(SessionEntry::id)
                .isEqualTo(session.entries().stream().map(SessionEntry::id).toList()).hasSize(13);
        assertThat(reopened.buildContext().messages().getFirst().toString()).contains(text);
        assertThat(store.load("A")).isEmpty();

        store.delete("a");
        assertThat(store.load("a")).isEmpty();
    }

    @Test
    void aWriterThatMissedAnEntryFails() {
        Session first = Session.open(store, "a");
        Session second = Session.open(store, "a");
        first.appendModelChange("faux", "one");

        assertThatThrownBy(() -> second.appendModelChange("faux", "two")).isInstanceOf(SessionException.class)
                .hasMessageContaining("another writer");
        assertThatThrownBy(() -> store.append("a", 5, first.entries())).isInstanceOf(SessionException.class);
        assertThat(ids(store, "a")).hasSize(1);
    }

    @Test
    void writersAtTheSameTimeCannotBothWin() {
        for (int round = 0; round < 20; round++) {
            int position = round;
            int writers = 4;
            var ready = new CountDownLatch(writers);
            var results = new ArrayList<CompletableFuture<Boolean>>();
            for (int i = 0; i < writers; i++) {
                Session session = Session.open(store, "a");
                String model = "m" + i;
                results.add(CompletableFuture.supplyAsync(() -> {
                    ready.countDown();
                    try {
                        ready.await();
                        session.appendModelChange("faux", model);
                        return true;
                    } catch (SessionException e) {
                        return false;
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                }, task -> Thread.ofVirtual().start(task)));
            }
            assertThat(results.stream().filter(CompletableFuture::join)).hasSize(1);
            assertThat(ids(store, "a")).hasSize(position + 1);
        }
    }

    @Test
    void anEntryStaysWhenTheCallerRollsBack() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbc.queryForObject("select count(*) from chat_entry", Long.class);
            Session.open(store, "a").appendModelChange("faux", "one");
            status.setRollbackOnly();
        });

        assertThat(ids(store, "a")).hasSize(1);
    }
}

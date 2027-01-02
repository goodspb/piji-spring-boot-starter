package com.goodspb.piji.samples.chat;

import com.goodspb.piji.session.SessionEntry;
import com.goodspb.piji.session.SessionEntryCodec;
import com.goodspb.piji.session.SessionException;
import com.goodspb.piji.session.SessionStore;
import java.util.ArrayList;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps conversations in the table of {@code schema.sql}, one row per entry. Copy it and change the table as you
 * like. Two things must stay: entries come back in the order they were added, and an append at a position that is
 * not the end of the conversation fails, because then another request has changed it.
 */
@Repository
class JdbcSessionStore implements SessionStore {

    private static final String LOAD = "select body from chat_entry where session_id = ? order by position";
    private static final String LAST = "select max(position) from chat_entry where session_id = ?";
    private static final String APPEND = "insert into chat_entry (session_id, position, body) values (?, ?, ?)";
    private static final String DELETE = "delete from chat_entry where session_id = ?";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    JdbcSessionStore(JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
        // The agent goes on as soon as an entry is stored, so it must not disappear when a caller rolls back.
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public List<SessionEntry> load(String sessionId) {
        return jdbc.query(LOAD, (row, number) -> SessionEntryCodec.DEFAULT.read(row.getString(1)), sessionId);
    }

    @Override
    public void append(String sessionId, int position, List<SessionEntry> entries) {
        var rows = new ArrayList<Object[]>(entries.size());
        for (SessionEntry entry : entries) {
            rows.add(new Object[] {sessionId, position + rows.size(), SessionEntryCodec.DEFAULT.write(entry)});
        }
        try {
            transaction.executeWithoutResult(status -> {
                // Positions have no gaps, so the last one tells how many entries there are.
                Integer last = jdbc.queryForObject(LAST, Integer.class, sessionId);
                int count = last == null ? 0 : last + 1;
                if (count != position) {
                    throw new SessionException("Session " + sessionId + " was changed by another writer: it has "
                            + count + " entries, not " + position);
                }
                jdbc.batchUpdate(APPEND, rows);
            });
        } catch (DuplicateKeyException e) {
            // Another writer stored the same position between the check and the insert.
            throw new SessionException("Session " + sessionId + " was changed by another writer", e);
        }
    }

    void delete(String sessionId) {
        jdbc.update(DELETE, sessionId);
    }
}

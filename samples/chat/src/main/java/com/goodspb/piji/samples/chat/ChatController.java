package com.goodspb.piji.samples.chat;

import com.goodspb.piji.agent.Agent;
import com.goodspb.piji.agent.Subscription;
import com.goodspb.piji.samples.chat.ChatSessions.ChatSession;
import java.io.IOException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** The HTTP API of the chat. Errors are problem details (RFC 9457). */
@RestController
@RequestMapping("/sessions")
class ChatController {

    /** A run may take minutes, so the response never times out by itself. */
    private static final long NO_TIMEOUT = 0;

    record Created(String id) {}

    record Message(@Nullable String text) {}

    private final ChatSessions sessions;

    ChatController(ChatSessions sessions) {
        this.sessions = sessions;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Created create() {
        return sessions.create()
                .map(session -> new Created(session.id()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Too many sessions; delete one first"));
    }

    /** Runs the agent on the message and streams {@link ChatEvent}s until the run ends. */
    @PostMapping("/{id}/messages")
    SseEmitter message(@PathVariable("id") String id, @RequestBody Message message) {
        ChatSession session = session(id);
        String text = message.text();
        if (text == null || text.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected some text");
        }
        if (!session.busy().compareAndSet(false, true)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This session is already answering a message");
        }
        var emitter = new SseEmitter(NO_TIMEOUT);
        Agent agent = session.agent();
        Subscription subscription = agent.subscribe(event -> {
            if (!send(emitter, ChatEvent.from(event))) {
                // The client went away: stop the run instead of paying for an answer nobody reads.
                agent.abort();
            }
        });
        // The run has its own thread, so the request thread is free while the reply streams.
        agent.prompt(text).whenComplete((done, error) -> {
            subscription.close();
            if (error != null) {
                send(emitter, ChatEvent.failure(String.valueOf(error.getMessage())));
            }
            session.busy().set(false);
            emitter.complete();
        });
        return emitter;
    }

    @PostMapping("/{id}/abort")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void abort(@PathVariable("id") String id) {
        session(id).agent().abort();
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable("id") String id) {
        sessions.delete(session(id).id());
    }

    private ChatSession session(String id) {
        return sessions.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No session " + id));
    }

    /** Sends the events; returns {@code false} if the client is gone. */
    private static boolean send(SseEmitter emitter, List<ChatEvent> events) {
        try {
            for (ChatEvent event : events) {
                emitter.send(SseEmitter.event().name(event.event()).data(event, MediaType.APPLICATION_JSON));
            }
            return true;
        } catch (IOException | IllegalStateException e) {
            // IllegalStateException: Spring already ended the response after an earlier failed write.
            return false;
        }
    }
}

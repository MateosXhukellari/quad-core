package al.hackathon.onboarding.live;

import al.hackathon.onboarding.security.CurrentUserResolver;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * #61: {@code GET /api/events}, a {@code text/event-stream}. Authenticated like every other endpoint (#59); the UI reads it
 * with {@code fetch} because {@code EventSource} cannot send the bearer token. Never put the token in the URL.
 */
@RestController
public class EventsController {

    private final LiveEvents events;
    private final CurrentUserResolver users;

    public EventsController(LiveEvents events, CurrentUserResolver users) {
        this.events = events;
        this.users = users;
    }

    @GetMapping(path = "/api/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events() {
        return events.subscribe(users.current());
    }
}

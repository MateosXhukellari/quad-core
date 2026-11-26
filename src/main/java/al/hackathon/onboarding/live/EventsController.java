package al.hackathon.onboarding.live;

import al.hackathon.onboarding.security.CurrentUser;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * #61: {@code GET /api/events}, a {@code text/event-stream}. Same session login as every other endpoint (#24),
 * so the browser's {@code EventSource} works as is.
 */
@RestController
public class EventsController {

    private final LiveEvents events;
    private final CurrentUser current;

    public EventsController(LiveEvents events, CurrentUser current) {
        this.events = events;
        this.current = current;
    }

    @GetMapping(path = "/api/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events() {
        return events.subscribe(current.require());
    }
}

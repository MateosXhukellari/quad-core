package al.hackathon.onboarding.live;

import al.hackathon.onboarding.security.CurrentUser;
import al.hackathon.onboarding.security.Role;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * #61: server-sent events for the role dashboards. Each subscriber only receives events for the cases it may see
 * (the {@link CurrentUser.AppUser#canSee} rule: employees only their own case). Event names and JSON payloads are the contract posted in #61:
 * {@code case.updated}, {@code input.created}, {@code input.acknowledged}, {@code decision.recorded}.
 */
@Component
public class LiveEvents {

    private static final Logger log = LoggerFactory.getLogger(LiveEvents.class);

    public static final String CASE_UPDATED = "case.updated";
    public static final String INPUT_CREATED = "input.created";
    public static final String INPUT_ACKNOWLEDGED = "input.acknowledged";
    public static final String DECISION_RECORDED = "decision.recorded";
    public static final String FOLLOW_UP_CREATED = "follow-up.created";
    public static final String FOLLOW_UP_UPDATED = "follow-up.updated";

    record Subscriber(SseEmitter emitter, CurrentUser.AppUser user) {
    }

    private final List<Subscriber> subscribers = new CopyOnWriteArrayList<>();
    private final AtomicLong ids = new AtomicLong();
    private final ScheduledExecutorService heartbeat;

    public LiveEvents(@Value("${app.live.heartbeat-seconds:20}") long heartbeatSeconds) {
        this.heartbeat = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("sse-heartbeat").factory());
        heartbeat.scheduleAtFixedRate(this::ping, heartbeatSeconds, heartbeatSeconds, TimeUnit.SECONDS);
    }

    /** Opens a stream for this user; sends {@code hello} first. No timeout: the heartbeat finds dead clients. */
    public SseEmitter subscribe(CurrentUser.AppUser user) {
        return subscribe(user, new SseEmitter(0L));
    }

    public SseEmitter subscribe(CurrentUser.AppUser user, SseEmitter emitter) {
        Subscriber s = new Subscriber(emitter, user);
        subscribers.add(s);
        emitter.onCompletion(() -> subscribers.remove(s));
        emitter.onTimeout(() -> subscribers.remove(s));
        emitter.onError(e -> subscribers.remove(s));
        Map<String, Object> hello = new LinkedHashMap<>();
        hello.put("name", user.displayName());
        hello.put("roles", user.roles().stream().map(Role::name).sorted().toList());
        hello.put("at", Instant.now().toString());
        send(s, SseEmitter.event().name("hello").data(hello, MediaType.APPLICATION_JSON));
        return emitter;
    }

    /**
     * Sends {@code type} with {@code data} (an {@code at} timestamp is added) to every subscriber that may see
     * {@code caseId}.
     */
    public void publish(String type, String caseId, Map<String, ?> data) {
        publish(type, caseId, data, u -> true);
    }

    /** As {@link #publish(String, String, Map)}, to the subscribers that may see the case <em>and</em> pass {@code also}. */
    public void publish(String type, String caseId, Map<String, ?> data, java.util.function.Predicate<CurrentUser.AppUser> also) {
        Map<String, Object> payload = new LinkedHashMap<>(data);
        payload.putIfAbsent("caseId", caseId);
        payload.put("at", Instant.now().toString());
        String id = String.valueOf(ids.incrementAndGet());
        for (Subscriber s : subscribers) {
            if (s.user().canSee(caseId) && also.test(s.user())) {
                send(s, SseEmitter.event().id(id).name(type).data(payload, MediaType.APPLICATION_JSON));
            }
        }
    }

    public int subscriberCount() {
        return subscribers.size();
    }

    void ping() {
        for (Subscriber s : subscribers) {
            send(s, SseEmitter.event().comment("ping"));
        }
    }

    private void send(Subscriber s, SseEmitter.SseEventBuilder event) {
        try {
            s.emitter().send(event);
        } catch (IOException | IllegalStateException e) {
            // Client went away: drop it. The emitter callbacks also remove it; this covers silent disconnects.
            subscribers.remove(s);
            try {
                s.emitter().completeWithError(e);
            } catch (RuntimeException alreadyClosed) {
                // the container already closed the async request; never let a dead tab fail the caller's write (#82)
            }
            log.debug("SSE subscriber dropped: {}", e.toString());
        }
    }

    @PreDestroy
    void shutdown() {
        heartbeat.shutdownNow();
        subscribers.forEach(s -> s.emitter().complete());
        subscribers.clear();
    }
}

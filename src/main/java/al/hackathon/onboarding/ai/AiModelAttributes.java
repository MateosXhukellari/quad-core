package al.hackathon.onboarding.ai;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Puts the AI mode on every Thymeleaf page so the layout can show the LIVE / OFFLINE badge. */
@ControllerAdvice
public class AiModelAttributes {

    private final AiModeService mode;

    public AiModelAttributes(AiModeService mode) {
        this.mode = mode;
    }

    @ModelAttribute("aiMode")
    public AiMode aiMode() {
        return mode.mode();
    }

    @ModelAttribute("aiBadge")
    public String aiBadge() {
        return mode.badge();
    }

    @ModelAttribute("aiReason")
    public String aiReason() {
        return mode.reason();
    }
}

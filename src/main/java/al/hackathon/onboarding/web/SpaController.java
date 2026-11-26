package al.hackathon.onboarding.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The Angular app is served from {@code static/index.html}. Deep links (a reload on {@code /cases/ONB-002}) are
 * forwarded to it so the Angular router can take over. {@code /api/**} is never matched here.
 */
@Controller
class SpaController {

    @GetMapping({"/cases", "/cases/{id}", "/actions", "/audit", "/my-dashboard", "/dashboard/{role}"})
    String forward() {
        return "forward:/index.html";
    }
}

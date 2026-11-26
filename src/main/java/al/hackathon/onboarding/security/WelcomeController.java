package al.hackathon.onboarding.security;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The public front door (#93).
 * <ul>
 *   <li>{@code GET /welcome}: the Angular landing page for visitors; someone already logged in goes straight to their
 *       role's dashboard ({@code /my-dashboard}).</li>
 *   <li>{@code GET /sign-in}: the landing page's Sign in button. Keycloak mode starts the OIDC login (the themed
 *       Keycloak form); local mode opens the local login form. Passwords are typed only there, never into the app.</li>
 * </ul>
 */
@Controller
public class WelcomeController {

    private final AuthProperties auth;

    public WelcomeController(AuthProperties auth) {
        this.auth = auth;
    }

    @GetMapping("/welcome")
    public String welcome(Authentication authentication) {
        boolean loggedIn = authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
        return loggedIn ? "redirect:/my-dashboard" : "forward:/index.html";
    }

    @GetMapping("/sign-in")
    public String signIn() {
        return auth.local() ? "redirect:/login" : "redirect:/oauth2/authorization/keycloak";
    }
}

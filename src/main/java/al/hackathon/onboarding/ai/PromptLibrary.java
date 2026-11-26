package al.hackathon.onboarding.ai;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Loads versioned prompt templates from {@code src/main/resources/prompts/*.st}.
 * Format: header lines {@code # version: x-vN}, then the template body. Placeholders are {@code {{name}}}
 * (not StringTemplate's single braces, so JSON examples in prompts need no escaping).
 */
@Component
public class PromptLibrary {

    public record Template(String name, String version, String body) {
    }

    public record RenderedPrompt(String name, String version, String system, String user) {
    }

    private static final Pattern VERSION = Pattern.compile("^#\\s*version:\\s*(\\S+)\\s*$", Pattern.MULTILINE);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");

    private final Map<String, Template> cache = new ConcurrentHashMap<>();

    public Template template(String name) {
        return cache.computeIfAbsent(name, PromptLibrary::load);
    }

    private static Template load(String name) {
        try {
            String raw = new ClassPathResource("prompts/" + name + ".st").getContentAsString(StandardCharsets.UTF_8);
            Matcher m = VERSION.matcher(raw);
            if (!m.find()) {
                throw new IllegalStateException("Prompt " + name + " has no '# version:' header");
            }
            String body = raw.lines().filter(l -> !l.startsWith("#")).reduce("", (a, b) -> a + b + "\n").strip();
            return new Template(name, m.group(1), body);
        } catch (IOException e) {
            throw new UncheckedIOException("Missing prompt " + name, e);
        }
    }

    public RenderedPrompt render(String name, Map<String, String> vars) {
        Template system = template("system");
        Template t = template(name);
        return new RenderedPrompt(name, system.version() + "+" + t.version(), system.body(), fill(t.body(), vars));
    }

    static String fill(String body, Map<String, String> vars) {
        Matcher m = PLACEHOLDER.matcher(body);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String value = vars.get(m.group(1));
            if (value == null) {
                throw new IllegalArgumentException("Prompt variable '" + m.group(1) + "' not provided");
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(value));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}

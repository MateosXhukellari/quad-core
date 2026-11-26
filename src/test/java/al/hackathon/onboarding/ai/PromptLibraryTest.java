package al.hackathon.onboarding.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Every prompt is versioned; versions are recorded with each call; missing variables fail loudly. */
class PromptLibraryTest {

    private final PromptLibrary prompts = new PromptLibrary();

    @ParameterizedTest
    @ValueSource(strings = {"system", "extractor.v1", "conflict-explanation", "readiness-rationale", "action-drafts"})
    void everyPromptHasAVersionHeader(String name) {
        assertThat(prompts.template(name).version()).matches("[a-z-]+-v\\d+");
    }

    @Test
    void renderCombinesSystemAndPromptVersions() {
        var r = prompts.render("conflict-explanation", Map.of("employee", "Eva Stone", "case_id", "ONB-005",
                "subject", "Technical readiness", "resolved", "Ready with Support", "rule", "authority",
                "note", "", "claims", "-", "context", "-"));
        assertThat(r.version()).isEqualTo("system-v1+conflict-explanation-v1");
        assertThat(r.user()).contains("Eva Stone (ONB-005)").doesNotContain("{{");
        assertThat(r.system()).contains("Never invent people");
    }

    @Test
    void missingVariableIsAnError() {
        assertThatThrownBy(() -> prompts.render("conflict-explanation", Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void jsonIsPulledOutOfFencesAndProse() {
        assertThat(JsonOutput.extract("```json\n{\"facts\":[]}\n```")).isEqualTo("{\"facts\":[]}");
        assertThat(JsonOutput.extract("Here you go: {\"facts\":[]} hope it helps")).isEqualTo("{\"facts\":[]}");
    }
}

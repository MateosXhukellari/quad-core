package al.hackathon.onboarding.web;

import org.springframework.security.test.context.support.WithMockUser;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Issue #30: locks the demo path at the web layer (offline mode, in-memory H2). The UI is Angular, so these tests
 * cover the JSON API each screen is built from, plus the deep-link forwarding to the Angular app.
 * The H2 database is shared by the cached test context and other tests decide on ONB-001/002/005/010, so the decision
 * tests here only write to ONB-004 and ONB-006.
 */
@WithMockUser(username = "coordinator", roles = "PMO_COORDINATOR") // #24: these scenarios are the coordinator's
@SpringBootTest
@ActiveProfiles("test")
class WebLayerTest {

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Nested
    class Dashboard {

        @Test
        void listsTenCasesHighestRiskFirst() throws Exception {
            mvc.perform(get("/api/cases"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(10)))
                    .andExpect(jsonPath("$[0].risk").value("HIGH"))
                    .andExpect(jsonPath("$[9].risk").value("LOW"))
                    .andExpect(jsonPath("$[*].caseId", hasItem("ONB-002")));
        }

        @Test
        void comparesTrackerStatusWithTheAiSuggestion() throws Exception {
            mvc.perform(get("/api/cases"))
                    // Nora: tracker "On Track" is not a readiness level, the copilot cannot assess -> mismatch, stale
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-003')].trackerLevel", hasItem(nullValue())))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-003')].suggestedLevel", hasItem("CANNOT_ASSESS")))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-003')].mismatch", hasItem(true)))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-003')].stale", hasItem(true)))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-003')].startDate", hasItem("2026-09-28")))
                    // Leo: tracker "Access Pending" = Pre-Onboarding = suggestion, but access is not usable -> blocked
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-002')].trackerLevel", hasItem("PRE_ONBOARDING")))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-002')].mismatch", hasItem(false)))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-002')].blocked", hasItem(true)));
        }

        @Test
        void reportsOfflineModeAndLabels() throws Exception {
            mvc.perform(get("/api/meta"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.aiMode").value("OFFLINE"))
                    .andExpect(jsonPath("$.aiOnline").value(false))
                    .andExpect(jsonPath("$.referenceDate").value("2026-10-14"))
                    .andExpect(jsonPath("$.readinessLevels.READY_WITH_SUPPORT").value("Ready with Support"))
                    .andExpect(jsonPath("$.sourceRoles.TECHNICAL_LEAD").value("Technical Lead"));
        }
    }

    @Nested
    class CasePage {

        @Test
        void leoShowsTheOrionBlockerAndAnAccessSupportAction() throws Exception {
            mvc.perform(get("/api/cases/ONB-002"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.employee.name").value("Leo Marin"))
                    .andExpect(jsonPath("$.findings[*].title", hasItem("Orion Portal: awaiting application-owner approval")))
                    .andExpect(jsonPath("$.access[?(@.system == 'Orion Portal')].gap", hasItem("AWAITING_APPROVAL")))
                    .andExpect(jsonPath("$.access[?(@.system == 'Orion Portal')].complete", hasItem(false)))
                    .andExpect(jsonPath("$.actions[?(@.action =~ /.*Orion Portal.*/)].ownerLabel", hasItem("Access Support")))
                    .andExpect(jsonPath("$.actions[?(@.action =~ /.*Orion Portal.*/)].dueDate", hasItem("2026-10-15")))
                    .andExpect(jsonPath("$.actions[*].draftMessage", everyItem(containsString("Leo"))));
        }

        @Test
        void evaShowsTheConflictWithTheTechnicalLeadWinning() throws Exception {
            mvc.perform(get("/api/cases/ONB-005"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.conflicts", hasSize(1)))
                    .andExpect(jsonPath("$.conflicts[0].resolvedLevel").value("READY_WITH_SUPPORT"))
                    .andExpect(jsonPath("$.conflicts[0].winning.source").value("TECHNICAL_LEAD"))
                    .andExpect(jsonPath("$.conflicts[0].winning.evidenceId").value("EV-03"))
                    .andExpect(jsonPath("$.conflicts[0].rejected[0].source").value("LINE_MANAGER"))
                    .andExpect(jsonPath("$.conflicts[0].rejected[0].level").value("FINAL_READY"))
                    .andExpect(jsonPath("$.conflicts[0].explanation", containsString("EV-03")));
        }

        @Test
        void evidencePanelHighlightsTheQuote() throws Exception {
            mvc.perform(get("/api/cases/ONB-002/evidence/EV-02")
                            .param("quote", "Orion Portal is still awaiting application-owner approval."))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.found").value(true))
                    .andExpect(jsonPath("$.before").value("Nova VPN is active. "))
                    .andExpect(jsonPath("$.match").value("Orion Portal is still awaiting application-owner approval."))
                    .andExpect(jsonPath("$.after").value(" Helix Service Desk has not yet been provisioned."))
                    .andExpect(jsonPath("$.source").value("Access Support → Project Manager"));
        }

        @Test
        void evidenceWithoutAMatchingQuoteIsShownWhole() throws Exception {
            mvc.perform(get("/api/cases/ONB-002/evidence/EV-01").param("quote", "not in this email"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.found").value(false))
                    .andExpect(jsonPath("$.before", startsWith("Please create Leo's Nova VPN")))
                    .andExpect(jsonPath("$.match").value(""));
        }

        @Test
        void evidenceOfAnotherCaseOrAnUnknownCaseIs404() throws Exception {
            mvc.perform(get("/api/cases/ONB-002/evidence/EV-03")).andExpect(status().isNotFound());
            mvc.perform(get("/api/cases/ONB-999/evidence/EV-01")).andExpect(status().isNotFound());
        }
    }

    @Nested
    class DecisionPanel {

        @Test
        void overrideWithoutReasonIsRejectedAndNothingIsSaved() throws Exception {
            decide("ONB-009", """
                    {"type":"OVERRIDE","overrideLevel":"SHADOWING","reason":"  ","decidedBy":"Test"}""")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail", containsString("reason")));
            mvc.perform(get("/api/cases/ONB-009/decisions"))
                    .andExpect(jsonPath("$.official").value(nullValue()))
                    .andExpect(jsonPath("$.history", hasSize(0)));
            mvc.perform(get("/api/cases/ONB-009/audit")).andExpect(jsonPath("$", hasSize(0)));
        }

        @Test
        void requestInfoWithoutReasonIsRejected() throws Exception {
            decide("ONB-008", """
                    {"type":"REQUEST_INFO","reason":"","decidedBy":"Test"}""")
                    .andExpect(status().isBadRequest());
        }

        @Test
        void acceptIsPersistedAndAppearsInTheAuditLog() throws Exception {
            decide("ONB-004", """
                    {"type":"ACCEPT","decidedBy":"Demo Coordinator"}""")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.decidedLevel").value("SHADOWING"))
                    .andExpect(jsonPath("$.aiSuggestedLevel").value("SHADOWING"))
                    .andExpect(jsonPath("$.aiSnapshot", containsString("suggested=SHADOWING")));

            mvc.perform(get("/api/cases/ONB-004/decisions"))
                    .andExpect(jsonPath("$.official.decisionType").value("ACCEPT"))
                    .andExpect(jsonPath("$.official.decidedBy").value("coordinator (PMO_COORDINATOR)"));
            mvc.perform(get("/api/cases/ONB-004/audit"))
                    .andExpect(jsonPath("$[0].eventType").value("DECISION_ACCEPT"))
                    .andExpect(jsonPath("$[0].actor").value("coordinator (PMO_COORDINATOR)"));
            mvc.perform(get("/api/audit"))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-004')].eventType", hasItem("DECISION_ACCEPT")));
            mvc.perform(get("/api/cases"))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-004')].officialLevel", hasItem("SHADOWING")));
        }

        @Test
        void overrideWithReasonSetsTheOfficialLevelButNotTheTrackerStatus() throws Exception {
            decide("ONB-006", """
                    {"type":"OVERRIDE","overrideLevel":"SHADOWING","reason":"Noah started shadowing on 13-Oct (call with TL)","decidedBy":"Test"}""")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.decidedLevel").value("SHADOWING"))
                    .andExpect(jsonPath("$.aiSuggestedLevel").value("PRE_ONBOARDING"));
            mvc.perform(get("/api/cases"))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-006')].officialLevel", hasItem("SHADOWING")))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-006')].trackerStatus", hasItem("Pre-Onboarding")))
                    .andExpect(jsonPath("$[?(@.caseId == 'ONB-006')].suggestedLevel", hasItem("PRE_ONBOARDING")));
        }

        @Test
        void unknownCaseAuditIs404() throws Exception {
            mvc.perform(get("/api/cases/ONB-999/audit")).andExpect(status().isNotFound());
        }

        private ResultActions decide(String caseId, String json) throws Exception {
            return mvc.perform(post("/api/cases/{id}/decisions", caseId).contentType(MediaType.APPLICATION_JSON).content(json));
        }
    }

    @Nested
    class ActionsBoard {

        @Test
        void groupsActionsByOwnerRole() throws Exception {
            mvc.perform(get("/api/actions"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].ownerRole").value("ACCESS_SUPPORT"))
                    .andExpect(jsonPath("$[0].actions[*].action.ownerRole", everyItem(is("ACCESS_SUPPORT"))))
                    .andExpect(jsonPath("$[0].actions[*].action.action", hasItem(containsString("Leo's Orion Portal"))))
                    .andExpect(jsonPath("$[?(@.ownerRole == 'TECHNICAL_LEAD')].actions[*].action.ownerRole",
                            everyItem(is("TECHNICAL_LEAD"))))
                    .andExpect(jsonPath("$[*].ownerRole", hasItem("LINE_MANAGER")));
        }
    }

    @Nested
    class AngularDeepLinks {

        @Test
        void appRoutesForwardToTheAngularApp() throws Exception {
            for (String path : new String[] {"/cases/ONB-002", "/cases", "/actions", "/audit", "/my-dashboard", "/dashboard/employee", "/dashboard/hr", "/dashboard/line-manager"}) {
                mvc.perform(get(path)).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
            }
        }
    }
}

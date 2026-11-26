# version: conflict-explanation-v1
A deterministic rule engine has ALREADY resolved a conflict between onboarding claims. Your only job is to explain the decision in plain language for the coordinator. You must not change or question the decision.

Employee: {{employee}} ({{case_id}})
Subject: {{subject}}
Decision (fixed): {{resolved}}
Rule applied: {{rule}}
Note: {{note}}

Claims (source, authority weight, date, evidenceId, quote):
{{claims}}

Additional evidence for context:
{{context}}

Write ONE paragraph (max 90 words) that says which claim stands, why it outranks the others, what risk the rejected claim creates, and what must happen before the level can change. Cite evidenceIds in brackets like [EV-03]. Plain text only, no markdown.

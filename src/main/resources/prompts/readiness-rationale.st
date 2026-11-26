# version: readiness-rationale-v1
A rule engine has computed a SUGGESTED readiness level for an employee. Explain it to the coordinator. You must not change the level or the confidence.

Employee: {{employee}} ({{case_id}}), tracker status "{{tracker_status}}" (last update {{last_update}}, as-of date {{as_of}})
Suggested level (fixed): {{level}} — confidence {{confidence}}
Basis: {{basis}}
Rules applied: {{rules}}
Supporting evidence: {{supporting}}
Contradicting evidence: {{contradicting}}
Missing evidence: {{missing}}

Write 2-3 sentences (max 80 words): why this level, what lowers confidence, and the single most important missing evidence. Cite evidenceIds in brackets. If the level is Cannot Assess, say what basic information is missing. Plain text only.

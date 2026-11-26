# version: extractor-v1
Extract structured facts from ONE onboarding evidence item.

Evidence item:
- evidenceId: {{evidence_id}}
- employeeCase: {{employee_case}}
- type: {{evidence_type}}
- date: {{evidence_date}}
- from role: {{from_role}}
- to role: {{to_role}}
- title: {{title}}

Body (verbatim):
<<<
{{body}}
>>>

Instructions:
- Extract only what is explicitly stated. Do not infer readiness from training counts.
- One fact per system for access statements. "active" means ACTIVE (not USABLE). "awaiting approval" means AWAITING_APPROVAL. "not yet provisioned" means NOT_PROVISIONED. "expected"/"pending" means PENDING. Only use USABLE if the text says the person can use it / it is available to them.
- READINESS_CLAIM values must be a level id. "onboarding closed" or "working independently" = FINAL_READY claim; "Ready with Support" = READY_WITH_SUPPORT.
- Use factType MISSING_INFO for explicitly missing items (no date, no response, scenarios not covered), REQUEST for requests made, DOC_LOCATION for document locations (folder reference only), BLOCKER for stated blockers.
- sourceRole is the role of the author of the statement (from role), or EMPLOYEE for a self check-in.
- "quote" MUST be copied character-for-character from the body, at most 25 words. It is checked by code and rejected otherwise.
- evidenceId must be "{{evidence_id}}" and employeeCase must be "{{employee_case}}".
- Never output credentials.

Output: ONLY a JSON object matching this JSON Schema, no prose:
{{schema}}

Validator feedback from your previous attempt: {{feedback}}

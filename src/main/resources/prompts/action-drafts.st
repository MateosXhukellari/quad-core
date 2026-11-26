# version: action-drafts-v1
Draft short follow-up emails for a PMO / Onboarding Coordinator. The actions, owners, due dates and priorities are FIXED by rules; you only write the message text. The coordinator will review and send manually.

Employee: {{employee}} ({{case_id}}), project {{project}}
Allowed people names (use no other names): {{allowed_names}}

Actions (JSON):
{{actions}}

For each action write a polite, specific email (max 110 words) to the owner: greeting using the owner name if given, otherwise the role ("Hi Access Support team,"); what is needed; the evidence with dates and evidenceIds; the due date; sign-off "PMO / Onboarding Coordinator". Never include credentials. Do not promise anything on behalf of others.

Output ONLY JSON: {"drafts":[{"actionId":"...","draftMessage":"..."}]}

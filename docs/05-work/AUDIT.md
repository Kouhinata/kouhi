# Phase audit by a second AI

At the end of each phase, an AI that did **not** write the code audits it. It only reports and changes nothing.

## Prompt

```
You are the auditor, not the builder.
Read README.md, the PRD and docs/04-plan/PHASE-[n].md.
Run tools/check-rules.sh.
Check the code against K-01 to K-16 and every
acceptance criterion of this phase.
Test on the Antigem virtual screen.
Report each problem with file, line, rule or FR ID,
and proof. Change nothing.
```

The phase closes only when the findings are fixed or the owner accepts them.

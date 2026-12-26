# Rule lock (for the owner)

CI goes red when `README.md`, `AGENTS.md`, `tools/` or `.github/` change without your approval.

## Set up once

1. Push the repo. The `lock` job fails and prints `Current lock: ...`.
2. On GitHub: Settings > Secrets and variables > Actions > Variables > New variable.
3. Name `RULES_LOCK`, value = the printed code. Run CI again.

## Give the AI a limited token

Use a fine-grained token for this repo only: **Contents: read and write**, **Actions: read**.
Do **not** give it Workflows, Variables or Administration.
GitHub then rejects its workflow changes and it cannot change the lock.

With your own login or a full token, the AI can get around the lock.

## When you approve a change

Read the change, then replace the value of `RULES_LOCK` with the new code from the failed run.

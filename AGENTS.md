# AI working protocol

## 1. Start (read only what you need)

1. `README.md`, all of it.
2. `docs/STATUS.md`.
3. Your task row in the phase file.
4. Only the documents listed under "Read first" in that phase file.

## 2. Opening report, 3 lines at most

```
Task   : T-xxx, ...
Folders: ...
Rules  : K-xx, ...
```

Then start. Exception: new UI needs a mockup and the owner's approval first.

## 3. Do the work

- Only that task's folders. Need to go outside: say why and ask.
- Write tests together with the code.
- Run `bash tools/check-rules.sh` before committing.
- Small mistakes you notice while working or testing are fixed in the same task, even when the owner's test list or an FR acceptance criterion does not mention them (K-15). Never only report or log them.
- Bugs outside the task folders that are not small: report them, do not change them.

Work locally: commit after each small step, **do not push each commit**. Build only on GitHub, never on the phone.

## 4. Prove it

Follow `docs/05-work/ANTIGEM-TESTING.md`. No proof, not done.

## 5. Close

1. When the task is finished locally: push once, wait for green CI, then do the Antigem test on that APK. If it fails, fix locally and push once when the fixes are ready.
2. Update `docs/STATUS.md` (overwrite, do not append).
3. Tick the task in the phase file.
4. Report briefly: what changed, proof, what could not be tested.

## Mandatory stops

- Failed twice on the same problem: go back to the last green commit, explain, ask.
- Antigem is unreachable: say so, do not claim it was tested.
- Deleting user data, replacing a core library, or changing the schema without a migration: ask first.

## Forbidden

- Editing locked files without the owner asking, or setting `RULES_LOCK` (K-16).
- Disabling tests or `check-rules.sh` to get green.
- Rewriting files nobody asked about.
- Answering with a plan or an apology instead of the work.

## Definition of done
- Never say done, fixed or passed for anything you have not seen pass. Otherwise say "not verified".
- Before pushing, run what can run here (check-rules.sh, Python tests; try new SQL with python3 sqlite3).
- A task closes only when: CI is fully green, the Antigem test passed on that exact APK, every FR item has proof, small gaps are fixed (not listed as "known gaps"), test files are removed from the device, and STATUS.md matches the proof.
- If a step cannot be done, stop and tell me. Do not close the task.

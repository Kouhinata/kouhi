# Self-testing on the Antigem virtual screen

The owner has an **Antigem** virtual screen so the AI can test its own work. Using it is mandatory. Do not use the owner's main screen.

Operate it with whatever tools Antigem provides in that session. If they are missing or fail, say so; do not guess and do not claim it was tested.

## Steps

1. Install the CI APK of the commit under test.
2. Run the acceptance-criteria scenario from scratch.
3. Screenshot before and after, then **look** at the images.
4. Act as a new one-handed user: where is it confusing, mis-tapped, too many taps, hard to reach?
5. Tap every button on the changed screens.
6. Check: empty, loading, error, long text, large font, light and dark, rotation.
7. Anything fails — or any small mistake you notice, even if it is not in the owner's test list or the PRD — fix it and repeat from step 1. Do not only note it (K-15).

## Proof format

```
Task     : T-xxx
Commit   :
Scenario : pass / fail
Images   :
Findings :
Not testable:
```

Screenshots do not go into the repo.

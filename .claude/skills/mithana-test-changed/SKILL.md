---
name: mithana-test-changed
description: Run only the Mithana unit tests related to what changed, and report a filtered result. Use after a code change in mithana-android to verify it, instead of running the full suite.
---

# Tests for what changed

`scripts/test-changed.sh` picks the tests (see its header for the rules; any Kotlin/strings change
also runs `TranslationsTest`, so new UI phrases need all 7 languages).

1. Preview which tests run (cheap): `bash scripts/test-changed.sh --list`
   - Since a commit: `bash scripts/test-changed.sh <commit> --list`
2. Run, output to a file:
   ```bash
   bash scripts/test-changed.sh > build/test-changed.log 2>&1; echo "exit $?"
   ```
3. Read only the result:
   ```bash
   grep -E "BUILD (SUCCESSFUL|FAILED)|tests completed|FAILED$" build/test-changed.log | head -20
   ```
   On failure, the failing test's details:
   ```bash
   grep -E "^\s+(at |.*Exception|.*expected)" -m 20 build/test-changed.log
   ```
   or the XML in `app/build/test-results/testDebugUnitTest/` (grep `<failure`, don't print it all).
4. Report: which tests ran, pass/fail, and what is not covered («No tests cover these changes»).

Full suite only for broad changes or before a release: `bash scripts/test-changed.sh --all`.

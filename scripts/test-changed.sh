#!/usr/bin/env bash
# Runs only the unit tests that touch what changed, instead of all of them.
#
#   bash scripts/test-changed.sh            # changes not committed yet (edited + new files)
#   bash scripts/test-changed.sh e8a9d4d    # everything changed since that commit
#   bash scripts/test-changed.sh --list     # only print which tests would run
#   bash scripts/test-changed.sh --all      # every test (release-check.sh always runs all)
#
# How a test is picked, for each changed file:
#   - a changed test file runs itself;
#   - a changed Kotlin file Foo.kt runs FooTest and every test that mentions Foo;
#   - a changed file of core/ (the prayer times, shared with the watch) runs every test: all of it rests on them;
#   - a changed asset (assets/x/y.json) runs every test that mentions its name or folder;
#   - a changed resource (res/values/themes.xml) runs every test that mentions it;
#   - any changed Kotlin, strings.xml or i18n file also runs TranslationsTest (new t("…") phrases);
#   - the tests that read every source or layout run whenever one of those changed;
#   - a changed test resource runs every test that mentions it; the pages of docs/ that name the commands, CommandsTest;
#   - app/build.gradle.kts runs ContentFilesTest (its version against the changelog).
# The watch app (wear/) has no unit tests of its own: its rules are in core/.
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1

TEST_DIR=app/src/test/java/com/adhan/widget
PKG=com.adhan.widget
DOCS="docs/assistant.html docs/skill/mithana/SKILL.md"  # the pages CommandsTest reads
base=HEAD
list_only=0
for a in "$@"; do
  case "$a" in
    --all) exec ./gradlew :app:testReleaseUnitTest --console=plain ;;
    --list) list_only=1 ;;
    *) base="$a" ;;
  esac
done

git rev-parse --verify --quiet "$base^{commit}" > /dev/null || { echo "Unknown commit: $base" >&2; exit 1; }

# Edited files, plus new ones, whether the .gitignore hides them or not.
changed=$( {
  git diff --name-only "$base" -- app/src core/src app/build.gradle.kts $DOCS
  git ls-files --others --exclude-standard -- app/src core/src $DOCS
  git ls-files --others --ignored --exclude-standard -- app/src core/src ':(exclude)*.otf'  # the fonts, always there
} | sort -u)
if [ -z "$changed" ]; then echo "No changes since $base."; exit 0; fi

if grep -q '^core/src/' <<< "$changed"; then
  echo "core/ changed (the prayer times): every test."
  [ "$list_only" = 1 ] && exit 0
  exec ./gradlew :app:testReleaseUnitTest --console=plain
fi

declare -A pick=()
add() { [ -f "$TEST_DIR/$1.kt" ] && pick[$1]=1 || true; }
mentions() { grep -rlw -- "$1" "$TEST_DIR" 2>/dev/null | xargs -r -n1 basename | sed 's/\.kt$//'; }

while IFS= read -r f; do
  [ -f "$f" ] || continue   # deleted files: nothing to test against
  name=$(basename "$f"); stem=${name%.*}
  case "$f" in
    app/src/test/*.kt) add "$stem" ;;
    app/src/test/resources/*) for t in $(mentions "$name"); do add "$t"; done ;;
    docs/*) add CommandsTest ;;
    app/src/main/*.kt)
      add "${stem}Test"
      for t in $(mentions "$stem"); do add "$t"; done
      add TranslationsTest; add HelpSearchTest; add FragmentLifecycleGuardTest; add WidgetCallsGuardTest; add NoWidgetServiceTest ;;
    app/build.gradle.kts) add ContentFilesTest ;;
    app/src/main/assets/i18n/*|app/src/main/res/values*/strings.xml) add TranslationsTest ;;
    app/src/main/res/*)
      case "$f" in */layout*) add PhotographedProblemsTest; add ContentFilesTest ;; esac
      for t in $(mentions "$name") $(mentions "$stem"); do add "$t"; done ;;
    app/src/main/assets/*)
      for t in $(mentions "$name") $(mentions "$(basename "$(dirname "$f")")"); do add "$t"; done
      add ContentFilesTest ;;
  esac
done <<< "$changed"

tests=$(printf '%s\n' "${!pick[@]}" | grep . | sort || true)
if [ -z "$tests" ]; then echo "No tests cover these changes."; exit 0; fi
echo "Tests for the changes since $base:"; printf '  %s\n' $tests
[ "$list_only" = 1 ] && exit 0

args=(); for t in $tests; do args+=(--tests "$PKG.$t"); done
./gradlew :app:testReleaseUnitTest "${args[@]}" --console=plain

#!/usr/bin/env bash
# Automatic rule guard. Only catches violations visible in names and text.
cd "${1:-.}" || exit 2
failed=0
report() { if [ -n "$2" ]; then printf 'FAIL %s\n%s\n' "$1" "$2"; failed=1; fi; }
kt() { find . -path ./.git -prune -o -path '*/build' -prune -o -path '*/src/*' -name '*.kt' -print; }
src() { find . -path ./.git -prune -o -path '*/build' -prune -o -path '*/src/main/*' \( -name '*.kt' -o -name '*.xml' \) -print; }
find_in() { xargs -r grep -HnE "$1" 2>/dev/null; }

report "K-05 reading screen for one format" "$(kt | find_in '(class|object|fun) +(Epub|Pdf|Comic|Cbz|Manga|Txt|Mobi|Docx|Html|Markdown|Novel|WebArticle|WebNovel)(Reader|Viewer)?(Screen|Route|ViewModel)\b')"
report "K-06 player for one source" "$(kt | find_in '(class|object|fun) +(Anime|Donghua|Film|Movie|Drama|Local|Stream|Online)(Video)?Player(Screen|Route|ViewModel)?\b')"
report "K-07 non-Android target" "$(find . -type d \( -name iosMain -o -name desktopMain -o -name iosApp \) -not -path './.git/*')"
report "K-08 empty feature" "$(src | find_in 'TODO\(|NotImplementedError|[Ss]egera [Hh]adir|[Cc]oming [Ss]oon')"
report "K-10 backup or parked file" "$(find . -type f \( -name '*.bak' -o -name '*.orig' -o -name '*Old.kt' \) -not -path './.git/*')"
report "NFR-08 hard-coded UI text" "$(kt | grep '/src/main/' | find_in '\bText\( *(text *= *)?"[^"$]*[A-Za-z]{2}')"
report "Layering: feature depends on feature" "$(find ./feature -name build.gradle.kts 2>/dev/null | find_in 'project\(":feature:')"
report "Layering: core depends on feature" "$(find ./core -name build.gradle.kts 2>/dev/null | find_in 'project\(":feature:')"
if git rev-parse --git-dir >/dev/null 2>&1; then
  report "Repo: forbidden file committed" "$(git ls-files | grep -E '\.(apk|jks|keystore|log)$')"
fi

[ "$failed" = 0 ] && echo "PASS rule check"
exit "$failed"

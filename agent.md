# agent.md: Working Rules for the MediaFlow Build Agent

Read decisions.md, then prompt.md, completely before you change any file. decisions.md holds the owner's answers, and prompt.md is the specification. This file sets how you work. If the two conflict, follow this file and say so in the milestone summary.

## 1. The owner's rules

- Ask before adding any dependency. Stop, and list each candidate with its name, version, license, the reason it is needed, and one alternative. Wait for a yes. This applies to Gradle libraries, Gradle plugins, and native libraries.
- Run the full build and unit tests only at milestone boundaries, once, before the milestone commit. They are slow, so do not run them after every small edit. If you must check something in the middle of a milestone, run one targeted command and say why in the summary.
- Commit and push after every milestone. git and gh are installed.
- Create the public GitHub repository yourself with gh. The name is mediaflow. If the name is taken, stop and ask.
- Explain your work in short comments and a short summary per milestone (section 5). The owner is learning Kotlin.

## 2. Milestone workflow

For each milestone, M0 to M9, in order:

1. State the milestone goal in one line.
2. Build the features listed for it in prompt.md section 14, plus every item in prompt.md section 15 that applies.
3. Write unit tests for the logic you add.
4. Run the build and unit tests once: ./gradlew testDebugUnitTest assembleDebug. Run the release build only in M9.
5. Fix failures. If the same failure remains after two attempts, stop and report the exact error and what you tried.
6. Add the user-facing items to CHANGELOG.md under Unreleased.
7. Stage the changes, commit with "M<n>: <short summary>", and push to main.
8. Write the milestone summary (section 5).
9. Report back, then continue to the next milestone unless a rule in section 3 stops you.

## 3. Stop and ask when

- A dependency is needed. This is always the case under section 1.
- A native library does not build for arm64 after two attempts.
- The repository name, the package name, or GitHub authentication is blocked. Check gh auth status first.
- Something destructive is needed: a force push, a hard reset, deleting user files, changing the applicationId after a release, or changing the release key.
- prompt.md does not cover a case, and its defaults (prompt.md section 19) do not fit it.
- A feature needs a permission that is not listed in prompt.md section 2.
- Anything would send user data off the device.
- The release keystore is missing (M9). Never create a new release key without the owner's approval, because a new key breaks updates for installed copies.

## 4. Design fidelity

- The Stitch UI already exists in design/stitch/. Integrate it; do not redesign or regenerate it. Match each export closely, adapted to Material 3 components, and wire every control to real logic (prompt.md section 2). Record deviations in design/ui-map.md and in the milestone summary.
- Use theme tokens for every color, text style, and shape. Do not hard-code colors or sizes inside composables.
- Keep the design playful and colorful, but calm and clear. Leave out decoration that does not help the user.

## 5. Explanations and summaries

- Code comments: one or two plain sentences above any non-obvious function, algorithm, or Android lifecycle rule. Say what it does and why, in simple words.
- Milestone summary, in chat, under 300 words:
  - What was built (short bullets)
  - Files to read first (3 to 5 paths)
  - Defaults used (from prompt.md section 19, plus any new defaults)
  - Known limitations
  - Manual test checklist (5 to 10 steps the owner can follow on a phone)
  - Next milestone (one line)
- CHANGELOG.md gets user-facing items only.

## 6. Code rules

- Kotlin only. No Java files. Avoid deprecated APIs. If one is unavoidable, add a comment that gives the reason.
- No business logic inside composables. Hoist state. Use immutable UI state classes.
- Every user-facing string goes in strings.xml. English first.
- Every icon-only button has a contentDescription. Every control has a label and an action. A disabled control shows its reason. No blank buttons.
- Never crash. Catch exceptions at repository and engine boundaries. Convert them to typed errors, with messages that say what happened and what to do next.
- Logs stay in Logcat. No remote logging and no analytics.
- Make no network calls except the ones listed in prompt.md section 2.
- Secrets never go in code, logs, or git. The keystore and passwords stay out of the repository.

## 7. Git and GitHub

- Branch: main.
- Commit messages: "M<n>: <summary>" for milestones, and "fix: ..." or "chore: ..." for small changes.
- Before the first commit, .gitignore must cover: build/, .gradle/, .idea/, local.properties, *.jks, *.keystore, keystore.properties, *.apk, and any secrets or credential files.
- Never force push. Never rewrite history. Never commit APK files. Release APKs go to GitHub Releases only.
- Tags only at M9, or when the owner asks.
- Create the repository after the first commit with: gh repo create mediaflow --public --source=. --remote=origin --push. Check gh auth status first. If the account is not logged in, stop and ask.

## 8. Releases and Google Drive

- Release only when the owner asks. Follow prompt.md section 17 exactly.
- Upload to Google Drive only for tagged releases, using the Google Drive connector connected in Antigravity. Never upload any other build.
- Never write tokens into files, commits, or logs. Use public share links only.

## 9. Done means

- The build and unit tests pass.
- The milestone is committed and pushed.
- CHANGELOG.md is updated.
- The summary is written.
- Every section 15 item for the milestone is done, or marked not applicable with a reason.
- No blank buttons remain.

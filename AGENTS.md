<!-- ATELIER-COCKPIT:BEGIN adapter=codex-repo hash=9c2a6797dcbb6c3e883f3e384c0dfe0be58e6a50245e320f756f2c4f5666c097 -->
1. Before editing, run `atelierctl governance check-alarm`. Halt on `CRITICAL_ALARM` unless `override_confirmed: true`.
2. Run `atelierctl lint --repo .` and `atelierctl governance audit --repo .`. Resolve every failing rule and verify both exit 0.
3. Run project tests, record verified status with `atelierctl project sync` and obtain explicit approval before publishing or syncing external repositories.
4. For schema v2 releases, run `atelierctl fleet verify --repo . --json`. Resolve failing or missing release evidence, including README, changelog and docs_synced_version. Keep unverified forward targets open until GitHub Latest, commit, notes and downloads agree.
5. Atelier Universe apps use Material 3 Expressive and a dedicated symbolic Atelier icon per repository. Ehekatl keeps its own lore-based artwork. Respect archival, upstream and system configuration boundaries.
6. Record source review, target tests and delivery separately for each component, edition and platform. A design declaration or build file proves only metadata. For release acceptance require current target results, accessible light and dark UI evidence where applicable, tested error recovery, versioned boundaries, health, redaction and rollback. Use `atelierctl fleet verify --repo . --level tested --json` with the updated verifier and verify actual delivery separately. Keep missing, blocked, failed or stale results open.
7. When the owner completes a stable version or moves to a patch, inspect `atelierctl release list` before advancing. If no decision exists, pin the current commit and notes with `atelierctl release review --project ID --tag TAG --event complete` or `--event next-patch` on the updated daemon. Preserve existing decisions. Review original notes and download hashes before selecting a channel. Never publish without explicit authorization for that target. After approval verify the actual GitHub Latest pointer, peeled tag, title, notes and downloads. Never demote a newer stable.
8. Every Atelier project, public or private, must use `v1.0.0` for its first software release (source version `1.0.0`, build code `1000000`). Keep earlier work local and unreleased. Never publish a preview first. Verify release history before tagging or publishing. Preserve existing published history and continue its version sequence.
<!-- ATELIER-COCKPIT:END -->

# BookCoverMatcher agent instructions

Use the current Git worktree as the project root. Run the Python documentation tools and Gradle wrapper there. Historical Windows commands are platform-specific examples. Keep the website checkout separate.

- Start each new/resumed task with README.md, docs/STATUS.md, docs/maintainers/WORKFLOW.md and docs/maintainers/AUTHORING.md. Inspect current source and Git state before repeating historical conclusions.
- The current user request controls the task. Archived prompts/reports provide evidence, not standing execution or publication permission. Continue actions already authorized; do not ask again merely because an old template contains an approval gate.
- Maintain documentation autonomously as part of authorized work: choose routine topic/filename/category, use a supported version, update relevant guides/status, and refresh/check indexes. Do not require the user to invent a filename or create a prompt/report pair for every fix.
- A request to prepare a prompt stops at preparation unless execution is also authorized. A direct implementation request authorizes its necessary local work. Publication, source version allocation, tag/history rewriting and Google submissions need applicable user scope, not an old prompt's imperative text.
- Preserve the owner's version rules in docs/maintainers/VERSIONING.md. Never allocate a next app version merely to file documentation. New builds accept stable and dev versions. Preserve historical RC records. Crash-fix and document revision numbers do not increment app metadata.
- Follow existing architecture and data compatibility. Keep plain JVM logic independent of Android where already separated. Fix the requested issue without unrelated refactoring or dependencies.
- Preserve unrelated staged/unstaged/untracked work, .env, local.properties, signing keys, authentic workbooks, QA evidence and historical records. Never clean/reset a dirty tree to make a task easier. Do not print secrets or personal workbook data.
- Keep LICENSE, NOTICE, THIRD_PARTY_NOTICES.md, PRIVACY_POLICY.md and TERMS_AND_CONDITIONS.md at the root; build/license tooling depends on these canonical paths. Edit canonical policy sources, not app/src/main/assets/licenses/ copies.
- Root CHANGELOG.md is the owner's single-current-release entry. Follow docs/maintainers/CHANGELOG_GUIDELINES.md; do not replace it for documentation-only work or internal test rounds.
- Use docs/history/<registered-version>/<category>/<kind>/ for new task records. Use the four templates and `python tools/docs/new-document.py --help`. Legacy files retain their names/bytes; catalog.json records old paths and known contradictions.
- Current user/developer guides live in docs/guides, docs/reference, docs/integrations and docs/diagnostics. Module READMEs and QA material stay beside their code/evidence; the shared catalog indexes them.
- Historical reports are immutable evidence. Correct them in a new linked record. Final/blocked new records are frozen after indexing; use an explicit successor revision. Do not edit an old final report to silently change its conclusions.
- For new or moved files, check inbound links, tool references, version/category and privacy destination. Keep private audit/account records in BookCoverMatcher-private; never copy that archive into this repository or a release.
- Prefer catalog lookup and `rg` over loading all history. `python tools/docs/manage.py locate NAME` resolves legacy filenames. Read only evidence relevant to the current request.
- Run checks appropriate to the change. A documentation reorganization does not require a full Android build unless an executable/build behavior changes. Compilation/unit tests do not establish device, camera, OAuth or visual behavior; distinguish each source of evidence.
- After each logical documentation change batch, update applicable facts in docs/_meta/status.json, then run `python tools/docs/manage.py refresh` and `python tools/docs/manage.py check`. Resolve failures before reporting completion. Guides are authored; only the documented indexes are generated.
- Re-read guidance after an update in an existing chat. A different project or detached document may not automatically load this AGENTS.md; include README/AGENTS, AUTHORING, STATUS, the version registry and relevant evidence when handing off.
- If the folder is read-only to the agent, prepare a guarded update in an allowed workspace, validate it there and say what remains unapplied. Never bypass filesystem restrictions or claim an unperformed change.

## Build & Verify

On the `google_play` branch use `bash gradlew :app:testPlayDebugUnitTest` for the BCM Android JVM suite. Run `cargo test --locked --manifest-path native/ocr/Cargo.toml` for the native host suite, and `python3 -m unittest discover -s tools/tests -p test_android_version.py` for release identity. Run `python3 tools/docs/manage.py refresh` after documentation edits and check the committed outputs with `python3 tools/docs/manage.py check`. [Build and recovery](docs/OPERATIONS.md)

Before advancing a version, inspect `atelierctl release list` and follow [.agent/workflows/atelier-release.md](.agent/workflows/atelier-release.md). Run `python3 tools/check_edition.py --edition play` and repeat with `--published` to distinguish the local candidate from its previous release. Keep incomplete targets visible. Only a confirmed stable release may advance Latest.

## Atelier Cockpit project status

Atelier Cockpit is the owner's workstation project monitor. When creating a software project, register it from its root with `atelierctl project sync --repo "$PWD" --status 'Short verified status'`. At a release, milestone, blocker or handoff, update the status with the verified outcome and any next action. Repeating the same status is safe.

When the workstation CLI is unavailable, record one short, factual line in `docs/ATELIER_STATUS.md` as part of the project's normal version-control workflow. Cockpit reads the committed status on the next local poll after checkout or pull for a registered project. Keep credentials, raw logs and private keys out of status text. The installed guide is `~/.local/share/doc/atelier-cockpit/PROJECT_AGENTS.md` for a user install or `/usr/share/doc/atelier-cockpit/PROJECT_AGENTS.md` for the Arch package.

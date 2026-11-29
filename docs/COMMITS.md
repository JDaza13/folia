# Commit messages

Folia follows [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/).
PRs are rebase-merged, so every commit lands on `main` exactly as written: each commit must
follow these rules, not just the last one. PR titles use the same format.

Commits that are already on `main` stay as they are; this applies from adoption onwards.

## Format

```
<type>[(<scope>)][!]: <description>

[body]

[footers]
```

- **type**: required, one of the types below.
- **scope**: optional, one of the scopes below. Leave it out when a change spans several areas.
- **`!`**: only for a breaking change (see [Breaking changes](#breaking-changes)).
- **description**: what the commit does, in English and the imperative ("add", "fix", not
  "added" or "adds"). Start it lowercase unless the first word is a name or an identifier
  (`SessionManager`, `SQLCipher`). No full stop at the end.
- The whole first line is **72 characters or fewer**.
- **body**: optional. Leave one blank line after the header. Say why the change is needed and
  what was wrong before; the diff already shows how. Wrap lines at 72.
- **footers**: optional. Leave one blank line after the body. Use git trailer style:
  `Token: value` or `Token #value`.

## Types

| Type       | Use it for                                                         |
|------------|--------------------------------------------------------------------|
| `feat`     | Something new staff can do or see: a screen, a setting, a capability |
| `fix`      | Wrong behaviour, a crash, or data shown or saved incorrectly        |
| `perf`     | Faster or lighter with the same behaviour                           |
| `refactor` | Code restructured, no change in behaviour                           |
| `test`     | Tests only: new tests, or test helpers such as `SandboxContext`     |
| `docs`     | Documentation only: `docs/`, `CLAUDE.md`, KDoc-only changes         |
| `build`    | Gradle, dependencies, versions, `gradle.properties`, R8 rules       |
| `ci`       | `.github/workflows` and the scripts they run (`scripts/check-commits.sh`) |
| `style`    | Formatting only, no code change                                     |
| `chore`    | Repo housekeeping that fits nothing above (for example `.gitignore`) |
| `revert`   | Undoing an earlier commit (see [Reverts](#reverts))                 |

When types overlap, pick the one that describes the change from staff's point of view: a
`fix` that needed a refactor is still a `fix`.

## Scopes

| Scope       | Area                                                                 | Mostly in                                             |
|-------------|----------------------------------------------------------------------|-------------------------------------------------------|
| `people`    | Clients: list, search, form, profile, pinned remark                  | `ui/people`, `PersonRepository`                       |
| `sessions`  | Session editor, timeline, services on a session, drafts, follow-ups  | `ui/sessions`, `SessionRepository`                    |
| `gallery`   | The Gallery tab and its service filter                               | `ui/sessions/Timeline.kt`                             |
| `photos`    | Camera, system photo picker, encrypted photo store, viewer, avatars  | `ui/photos`, `data/photos`                            |
| `employees` | Employee management and profiles                                     | `ui/employees`, `EmployeeRepository`                  |
| `lock`      | Employee picker, sign-in, auto-lock, background lock                 | `ui/picker`, `core/session`, `ui/FoliaRoot.kt`        |
| `settings`  | Business profile, service catalog, language, appearance              | `ui/settings`, `BusinessProfileRepository`, `ServiceRepository` |
| `theme`     | Colours, palettes, dark mode                                         | `ui/theme`, `core/model/BrandColors.kt`               |
| `backup`    | `.folia` format, export/restore, the debug hook, Drive (later)       | `core/backup`, `data/backup`, `src/debug`             |
| `db`        | Room schema, migrations, DAOs, the activity log                      | `data/db`, `app/schemas`, `ActivityLogger`            |
| `security`  | Keys, SQLCipher passphrase, `AccessPolicy`, `EmployeeVerifier`, `FLAG_SECURE` | `core/security`, `data/security`             |
| `i18n`      | Translation-only changes                                             | `res/values*/strings.xml`                             |
| `deps`      | Dependency updates (with `build`)                                    | `gradle/libs.versions.toml`                           |

There is no `session` scope. It would be ambiguous between a client's sessions (`sessions`)
and the signed-in employee's session (`lock`), the same clash the code avoids with
`ServiceSession` and `SessionManager`.

When an area grows that fits no scope, add a row here in the same PR.

## Footers

| Footer                              | When                                                                     |
|-------------------------------------|--------------------------------------------------------------------------|
| `Refs: #1 (F-19)`                   | The commit works on an issue. Add the finding ID for review items, so `git log --grep F-19` finds it. |
| `Closes #12`                        | The commit finishes an issue; GitHub closes it when the commit reaches `main`. |
| `BREAKING CHANGE: <what and why>`   | See [Breaking changes](#breaking-changes).                                |
| `Co-Authored-By: <name> <email>`    | Anyone else who wrote the change, including an AI assistant. Always last. |

Each footer token uses `-` instead of spaces (`Co-Authored-By`). The one exception is
`BREAKING CHANGE`, which is always written in capitals.

## One change per commit

- Each commit has one type. If a commit needs two (`fix` and `docs`, say), split it.
- Tests go in the same commit as the code they check. A `test` commit is only for test-only work.
- A schema bump goes in one commit with its migration, its exported schema in `app/schemas/`,
  its `MigrationTest` case, the `OlderSchemaRestoreTest` seed for the version it leaves behind
  and the golden backup of its new version (`GoldenBackupTest`).
- A format bump (`BackupManifest.FORMAT_VERSION`) goes in one commit with the golden backup of
  its new format. Never delete or regenerate an older golden backup: they are the proof that
  backups made by older apps still restore.
- A new UI string goes in one commit in both languages (`values/` and `values-es/`).

## Breaking changes

For Folia, what other things depend on is the data already on devices and the backups people
have made. So this is the compatibility promise:

1. An update keeps all the data of the version it replaces. Every schema bump has a migration.
2. A newer app restores any backup an older app made.
3. An update keeps working on every device the previous version supported.

A commit that breaks any of these is a breaking change. Mark it with `!` in the header, and add
a `BREAKING CHANGE:` footer saying what stops working and what people have to do about it.
For example:

- dropping restore support for an older `.folia` format or schema version
- changing keys or encryption in a way that can leave existing data or backups unreadable
- raising `minSdk`, which drops devices
- removing stored data or a setting that existing installs already have

These are **not** breaking:

- a schema bump with its migration
- raising `BackupFormat.FORMAT_VERSION` while older backups still restore (`GoldenBackupTest`
  restores a real backup of every older format)

Older apps never promise to read newer data. After either change, though, devices that haven't
updated refuse the new backups (`TooNew`), so say so in the body: every device of a business
needs to update before backups move between them.

## Reverts

Use the `revert` type, give the reverted commit's header as the description, and list the
reverted SHAs in a `Refs` footer:

```
revert: fix(lock): keep the session while overlapping pickers are open

Refs: 26a314a
```

## Versioning

The app is at `versionName 0.1.0`. When releases start, the types decide the version bump:

- `fix` and `perf` bump the patch version.
- `feat` bumps the minor version.
- A breaking change bumps the major version, or the minor one while the app is still 0.x.

Nothing reads commits automatically yet.

## Examples

Recent `main` commits, as they would be written under this standard:

| As written                                                                | Under this standard                                                        |
|---------------------------------------------------------------------------|----------------------------------------------------------------------------|
| Ignore demo/ and .folia fixtures so they never reach the public repo      | `chore: ignore demo/ and .folia fixtures`                                  |
| SessionManager: injectable clock, unit tests, reentrant background-lock guard | Two commits: `refactor(lock): inject the clock into SessionManager`, then `fix(lock): keep the session while overlapping pickers are open` (with its tests) |
| Session time picker follows the device's 12/24-hour setting               | `fix(sessions): use the device's 12/24-hour clock in the time picker`      |
| Instrumented tests: SQLCipher migrations and backup round trip            | `test(db): check every migration on SQLCipher`, then `test(backup): restore a backup on a second sandboxed device` |
| CI: build, unit tests and lint on pushes to main and PRs                  | `ci: build, unit-test and lint every PR and push to main`                  |
| CLAUDE.md: the keep-installed test setting is fragile; ignore .kotlin/    | `docs: warn that leaveApksInstalledAfterRun is fragile`, then `chore: ignore .kotlin/` |
| Encrypted backup engine (.folia) with a debug-only adb hook               | `feat(backup): add the encrypted .folia export and restore engine`         |

A full message:

```
fix(lock): keep the session while overlapping pickers are open

withoutBackgroundLock used a boolean, so when a permission prompt and
the photo picker overlapped, the first one to finish re-armed the
background lock while the second was still open. Count the holds
instead, so the lock comes back only when the last one ends.

Refs: #1 (F-19)
Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

A breaking change (hypothetical):

```
feat(backup)!: stop restoring format-1 backups

Each old format kept restorable is another restore path that needs its
own tamper and crash tests.

BREAKING CHANGE: backups made before 0.4.0 no longer restore. Restore
them with 0.3.x first, then make a new backup.
```

## Checks

The **Commit messages** workflow (`.github/workflows/commits.yml`) runs on every PR, and runs
again when the PR's title changes. It runs `scripts/check-commits.sh` on the PR title and on
every commit the PR adds, skipping merge commits. The check fails when:

- the type or scope isn't in the tables above. The script reads them from this file, so adding
  a row is all it takes to allow a new one.
- the first line doesn't follow `<type>[(<scope>)][!]: <description>`, is over 72 characters,
  or ends with a full stop or a space.
- the second line isn't blank.
- a `BREAKING CHANGE` footer isn't in capitals.
- a `fixup!`, `squash!` or `amend!` commit is left in. Rebase-merge would keep it as it is.

Wording, mood and the choice of type are for review.

Check your commits before pushing:

```
bash scripts/check-commits.sh origin/main..HEAD
```

To fix the last commit's message, run `git commit --amend`. For older commits, run
`git rebase -i origin/main` and mark them `reword`. Then push with `--force-with-lease`.

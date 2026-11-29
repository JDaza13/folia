# Folia — notes for working on this repo

Folia keeps the history (sessions: services, observations, photos) of the people a business serves, on a shared
Android tablet/phone. First client: an aesthetics clinic, but nothing may assume "clinic".

**Read `docs/PRODUCT.md` before building a feature** — it has the approved screens, data
model, photo/backup design and security decisions.

## Hard rules
- **Business-agnostic.** Never hard-code "patient"/"paciente" in UI. Use `LocalTerms`
  (`ui/theme/Terms.kt`), driven by the business profile's `Terminology`.
- **Bilingual UI (en + es).** Every user-facing string goes in `res/values/strings.xml` AND
  `res/values-es/strings.xml`. Text typed by staff (names, observations, services) is stored and shown exactly
  as typed — never translated.
- **Everything stays on the device, encrypted.** Room + SQLCipher; the DB passphrase is wrapped
  by an Android Keystore key (`data/security/DatabaseKeyProvider.kt`). OS backup is disabled;
  `FLAG_SECURE` is on. Don't log personal data.
- **Every write is attributed.** The actor is always `SessionManager.currentEmployee`; record
  `created_by`/`updated_by` and write an `ActivityLogger` entry for create/update/delete.
- **Security seams, not ad hoc checks.** Ask `AccessPolicy.can(actor, Permission.X)` before
  privileged actions; picker verification goes through `EmployeeVerifier`. Today these are
  `AllowAllPolicy` / `NoVerification` (bound in `di/AppModules.kt`). Adding PINs or roles =
  new implementation + new binding, no screen changes.
- **Employees are never deleted**, only deactivated.

## Architecture
- Single activity (`MainActivity`, AppCompat for runtime language switching), Jetpack Compose,
  Material 3, Hilt, type-safe Navigation Compose.
- `ui/FoliaRoot.kt` is the lock gate: no session → locked graph (picker, employee management);
  session → unlocked graph, rebuilt from scratch for every session.
- Auto-lock: inactivity watchdog in `SessionManager` + app-to-background via `ProcessLifecycleOwner`.
  Flows that leave the app on purpose (system photo picker) must wrap in
  `SessionManager.withoutBackgroundLock { }`.
- Theme: `ThemePreset` → `Brand` (light) / `darkBrand` → Material color scheme (`ui/theme/Theme.kt`).
  Light/dark comes from the business profile's `Appearance`. Don't hard-code colors; the few
  outside the scheme (allergy chips, avatars) read `LocalDarkTheme`.

## Roadmap
1. ✅ Project, encryption, business profile, employees, picker/lock, settings
2. ✅ People (CRUD, search, profile); custom profile fields: tables only, editor UI later.
3. ✅ Sessions + timeline (first built as "notes", see 5b). New sessions autosave as the author's
   DRAFT (only they see/resume it, also after a lock); saved sessions are FINAL. Edits of saved
   sessions apply on Save.
4. ✅ CameraX capture + system photo picker, encrypted photo store (`data/photos/PhotoStore.kt`,
   Tink streaming AEAD, keyset wrapped by a Keystore key), photos on sessions, optional profile
   photo for employees and people.
5. ✅ (basic) Gallery tab: photos by month, viewer links to the session.
   Still to do: purge job for soft-deleted people/sessions (delete their photo files).
5b. ✅ Notes → **Sessions** (spec in `docs/PRODUCT.md`): service catalog in Settings, services +
   observations + follow-up date per session, Before/After on photos, gallery filter by
   service, pinned remark on the profile. Code type `ServiceSession` (never collide with
   `SessionManager`). DB v4, manual `MIGRATION_3_4` (`data/db/Migrations.kt`) turns each old
   note into a session. The word "note" survives only in that migration and old schemas.
6. Encrypted backup/restore file (password-wrapped keys), then optional PINs/roles

## Building
Open in Android Studio (Ladybug or newer), JDK 17+, `./gradlew assembleDebug`.
Run unit tests with `./gradlew testDebugUnitTest`.
Room schemas are exported to `app/schemas/` — commit them; write a migration for every
version bump.

Phase 1 was written without being able to compile (no Android SDK where it was authored).
If something fails to build, fix the code rather than downgrading the architecture, and
keep dependency versions in `gradle/libs.versions.toml`.

## Workflow
- Small commits per feature; build (`assembleDebug`) and run unit tests before committing.
- Verify UI changes on an emulator or device (install with `./gradlew installDebug`).
- New screens follow the mockup specs in `docs/PRODUCT.md`.

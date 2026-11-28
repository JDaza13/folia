# Folia — notes for working on this repo

Folia keeps the history (notes + photos) of the people a business serves, on a shared
Android tablet/phone. First client: an aesthetics clinic, but nothing may assume "clinic".

**Read `docs/PRODUCT.md` before building a feature** — it has the approved screens, data
model, photo/backup design and security decisions.

## Hard rules
- **Business-agnostic.** Never hard-code "patient"/"paciente" in UI. Use `LocalTerms`
  (`ui/theme/Terms.kt`), driven by the business profile's `Terminology`.
- **Bilingual UI (en + es).** Every user-facing string goes in `res/values/strings.xml` AND
  `res/values-es/strings.xml`. Text typed by staff (names, notes) is stored and shown exactly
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
- Theme: `ThemePreset` → `Brand` → Material color scheme (`ui/theme/Theme.kt`).

## Roadmap
1. ✅ Project, encryption, business profile, employees, picker/lock, settings
2. ✅ People (CRUD, search, profile); custom profile fields: tables only, editor UI later.
3. ✅ Notes + timeline. New notes autosave as the author's DRAFT (only they see/resume it, also
   after a lock); saved notes are FINAL. Edits of saved notes apply on Save.
4. ✅ CameraX capture + system photo picker, encrypted photo store (`data/photos/PhotoStore.kt`,
   Tink streaming AEAD, keyset wrapped by a Keystore key), photos on notes, optional profile
   photo for employees and people.
5. ✅ (basic) Gallery tab: photos by month, viewer links to the note.
   Still to do: purge job for soft-deleted people/notes (delete their photo files).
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

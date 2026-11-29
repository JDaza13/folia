# Folia — product decisions and specs

Context for anyone (human or AI) continuing the work. Decisions here came from the
planning sessions with the client; change them only on purpose.

## The product
A shared Android device (usually a tablet) at a business. Staff unlock the device, open
Folia, pick themselves from the employee picker, and manage the people the business serves:
a profile ("head data") plus a history — a timeline of **sessions** (what was done, by whom,
what was observed, photos).
First client is an aesthetics clinic; the app must work for any business (clinic, studio,
gym, school, vet), so wording, fields and look come from the **business profile**.

Name: **Folia** is the project/code name. The visible name is per business (business
profile name). Before a public Play Store release, the product name needs a trademark check
("Folia: Chronic Symptom Tracker" exists on Google Play).

## Screens (from the approved mockups)
Phone layout first; tablets use the same screens with adaptive grids.

1. **Employee picker = lock screen** — "Who's using the device?", grid of big name tiles
   (avatar initials + color, name, role). Link "Manage employees". Language chips.
2. **Manage employees** — list (active first, then "Inactive"), tap to edit in a bottom
   sheet: name, role/title (free text, optional), avatar color, active switch.
3. **People list** (home) — title "Clients"; search by name or ID; rows with
   initials avatar, name, "F · 34 y · ID 1029", last updated, number of sessions; extended FAB
   "New <person>". Top bar: current employee avatar + lock icon (tap = lock), overflow menu
   (Employees, Settings).
4. **New / edit person** — required: first name, last name, gender (Female/Male/Other
   segmented buttons), date of birth (date picker; age shown read-only, computed), ID number.
   Optional: ID type (CC, TI, CE, Passport — make the list configurable later), phone, blood
   type, allergies (chips with add/remove), emergency contact name + phone. Footer: "Required
   fields only; the rest can be added later". Same form pre-filled for editing.
5. **Person profile** — header (avatar, name, "F · 34 y · ID") + tabs **Profile | Timeline |
   Gallery**. Profile tab: key/value card, allergies chips (red-ish), emergency contact,
   "Created … · Last edited …", a line "Last session: <services> · <date>" and an optional
   pinned remark (one free-text line, e.g. "prefers afternoons"). FAB "New session". Edit (pencil) and overflow (delete) in app bar.
6. **Timeline** — vertical line with dots; each session card: date · time, attended by,
   service chips as the heading, observations, photo thumbnails (with Before/After badge),
   "Follow-up: <date>" when set. Newest first. Camera FAB opens New session.
7. **New / edit session** — date + time (default now); **services**: chips picked from the
   business catalog, plus "Other…" for a one-off free-text service (at least one service or
   some observations required to save; photos alone keep a draft but can't be saved); **observations** (multi-line, saved exactly as typed);
   photos strip with remove buttons, each photo has a **Before / After** toggle (unset by
   default, one tap to set);
   optional **follow-up date** (quick chips: 1 week, 15 days, 1 month, 3 months, pick date).
   Buttons "Take photo" (in-app CameraX) and "Pick image" (system photo picker).
   Shows "by <current employee>".
8. **Gallery** — all photos of the person grouped by month, 3-column grid, filter chips by
   service; tapping opens the photo with a bar linking to its session. Later: side-by-side
   Before/After of the same service.
9. **Settings** — business name, **main color** (round swatches with a check, plus "Custom" →
   color picker: hue + intensity sliders, hex code, live light/dark preview; the whole palette
   is derived from it with readable contrast), **appearance** (segmented button with icons:
   Automatic = follow the device / Light / Dark), language, auto-lock minutes,
   **Services** (catalog editor: add, rename, reorder, deactivate — never delete, so old
   sessions keep their label).

Mockup palette (default main color, clinic teal): primary #0F766E, primary container #E0F0EE, ink #14202B,
muted #5B6670, ground #F6F7F9, outline #D5DAE0, allergy chip bg #FDECEA / text #9B1C1C.
Mockups used IBM Plex Sans; the app currently uses the system font (bundling fonts per
business profile is a later item).

## Data model (planned beyond phase 1)
All tables carry `created_at`, `updated_at`, `created_by`, `updated_by` (employee ids).

- `people`: id, first_name, last_name, gender (FEMALE/MALE/OTHER), birth_date (epoch day),
  id_type, id_number, phone, blood_type, allergies (JSON list), emergency_name,
  emergency_phone, deleted_at (soft delete).
- `custom_fields` (per business): id, label, type (TEXT/NUMBER/DATE/CHOICE/BOOLEAN), options
  (JSON), position, active. `person_field_values`: person_id, field_id, value. Table now,
  editor UI later.
- `services` (per business catalog): id, name (as typed, not translated), position, active.
- `sessions` (was `notes`): id, person_id, occurred_at, observations (was `body`),
  follow_up_on (epoch day, nullable), status (DRAFT/FINAL), author_id (= created_by),
  deleted_at.
- `session_services`: session_id, service_id (nullable), custom_name (nullable, for "Other…"),
  position. Exactly one of service_id / custom_name is set.
- `photos`: id, session_id, person_id, file_name, taken_at, width, height, taken_by,
  stage (NONE/BEFORE/AFTER).
- `people.pinned_remark` (nullable text).
- Migration from notes: each note becomes a session; a non-blank title becomes a
  `custom_name` service; body → observations; photos keep their files, stage NONE.
- Deleting a person cascades to sessions and photos (after a confirm dialog + undo snackbar).
  Prefer soft delete with a purge job.
- Age is always computed from birth_date, never stored.

## Photos
- Captured in-app with CameraX so images never land in the public gallery.
- Downscale to ~2000 px long edge, JPEG ~85 (≈0.5–1 MB) for manageable backups.
- Stored under `filesDir/photos/`, encrypted (Tink streaming AEAD, keyset wrapped by a
  Keystore key, same pattern as `DatabaseKeyProvider`). Decrypt to memory for display.
- System photo picker leaves the app: wrap in `SessionManager.withoutBackgroundLock { }`.

## Employees, session, security
- Pick yourself → session starts; session is memory-only. Locks on: lock button, inactivity
  (business profile minutes), app to background. Lock = back to picker, unlocked nav graph
  discarded.
- Unfinished session record when the app locks: keep it as a draft owned by that employee;
  reopen only for the same employee.
- Naming: in the UI, **Session/Sesión** always means a person's visit. The employee's
  logged-in period is never called a session in the UI ("unlocked", "in use"). In code the
  domain type is `ServiceSession` (table `sessions`) so it never collides with
  `SessionManager`.
- Today: no PINs, everyone can manage everything. Later (client decision pending): optional
  4-digit PIN per employee (implement `EmployeeVerifier`, store salted hash in `pin_hash`) and
  role permissions (implement `AccessPolicy` using `access_level`).

## Backup (phase 6)
OS backup can't work (Keystore keys never leave the device), so Folia writes its own file.
**Built (engine, no UI yet):** `BackupManager` (`data/backup/`) + format in
`core/backup/BackupFormat.kt`. A `.folia` file is a ZIP: `manifest.json` (format, schema
version, photo count, KDF params, sealed keys — no personal data), `database.db` (SQLCipher,
random backup key), `photos/*.enc` (Tink streaming AEAD, random backup keyset). The two backup
keys are sealed with AES-256-GCM under a key from the backup password (PBKDF2-HMAC-SHA256,
600k iterations; Android has no built-in Argon2/scrypt); the manifest header is bound into the
GCM tag. Device keys never leave the device: export re-encrypts for the backup keys, restore
re-encrypts for the new device's keys, so a backup moves between devices. Restore verifies the
password and the whole file, stages everything, then swaps the DB and photos and needs an app
restart; an older backup is migrated by Room on the next open, a newer one is refused. Works on
plain streams, so a local file, Google Drive and test fixtures share the code.
**Next:** Google sign-in + Drive upload/download of the same stream (`drive.file` scope only),
backup/restore screens (password twice, "forgotten password = unrecoverable" warning),
optional nightly WorkManager backup.

## Theming / white-label
- Now: in-app business profile (name, main color, light/dark). Wording is fixed to "clients"
  until per-company config is decided. Later: logo image, bundled font choice, export/import of
  the profile.
- Later: Gradle product flavors to ship a separate branded app per client (own icon, name,
  applicationId, preloaded profile).

## Compliance note
First client is in Colombia: clinical records rules (Resolución 1995 de 1999) and personal
data protection (Ley 1581 de 2012) — retention and privacy expectations to validate with the
client. Device-only storage makes backups important.

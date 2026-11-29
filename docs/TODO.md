# Folia — to do and ideas to explore

Working list. **To do** = decided, waiting to be built. **Ideas** = worth exploring, not decided;
talk to the client before building. Move items to `PRODUCT.md` once they are specced, and
delete them here when done.

## To do

### 1. Google Drive backups
The encrypted `.folia` engine is done (`data/backup/BackupManager.kt`, format in
`core/backup/BackupFormat.kt`). Each export is a **full** backup: the database plus every photo,
re-encrypted with fresh keys every time. That's right for a manual export and for moving to a
new tablet, but not for nightly Drive backups.

**Is Drive feasible for a regular business? Yes, if backups are incremental.** Photos are
almost the whole backup and they keep piling up, while the database stays small. For scale:
a business with ~100 clients and a few employees, 3–5 photos per session at ~0.5 MB each,
reaches a few GB of photos within two years (more with weekly sessions), against ~10 MB of
database. Uploading all of that every night would take hours on a normal connection, and a
free Google account (15 GB) would hold only a couple of copies. Uploading only what changed
keeps nightly backups to a few MB.

**How to optimize the current backups for Drive:**
- **Upload each photo once.** A saved photo never changes (new photos get new file names), so
  Drive keeps one encrypted file per photo (`photos/<name>.enc`) and a night uploads only the
  photos Drive doesn't have yet.
- **Back up the database as small snapshots.** Each run uploads a snapshot (database +
  manifest, ~10 MB) to `snapshots/<business> <yyyy-MM-dd HH.mm>.folia-db`; its manifest lists
  the photo names it needs.
- **Keep one backup key for Drive photos.** Today every export creates fresh keys, which would
  force re-uploading every photo. A stable photo keyset, created once and sealed with the backup
  password (like today's keys), lets photos be reused across runs. Changing the password
  re-seals the keyset; it doesn't re-upload photos.
- **Retention by snapshot, not by full copy.** Keep many cheap snapshots (e.g. 14 nightly +
  6 monthly), then delete photos no remaining snapshot lists (this is also where the purge
  job's deletions reach Drive).
- **Restore** downloads one snapshot and the photos it lists, then reuses `restore()`'s
  verify-stage-swap path. Needs ~2× the photo space free on the tablet while staging.
- **Don't spend effort compressing.** Photos are already JPEG and encrypted, so the ZIP
  already stores them without compression; the savings come from not re-uploading.
- It's a new backup format version (the `.folia` file stays as is); write it down in
  `PRODUCT.md` and add a golden backup for it, as for any format change.

- [ ] **Google sign-in** with Credential Manager + the Drive REST API, scope **`drive.file`
      only** (the app sees just the files it created). Broader scopes need Google's security
      review (weeks). Needs a Google Cloud project, OAuth consent screen and the app's SHA-1s
      (debug + release keystores).
- [ ] **Incremental engine** (optimizations above): stable Drive photo keyset, snapshot =
      database + manifest with its photo list, upload only missing photos (resumable uploads),
      list snapshots (date, schema version), restore one snapshot.
- [ ] **Retention**: prune snapshots (e.g. 14 nightly + 6 monthly), then photos no snapshot
      needs.
- [ ] **Nightly automatic backup** with WorkManager (charging + unmetered network), using a
      password stored only as a Keystore-wrapped secret; show "last backup: …" in Settings.
- [ ] **First upload** for a business already using the app can be GBs: run it on Wi-Fi
      while charging, resumable, with progress shown; later nights are small.
- [ ] Check **ZIP64** on Android for full `.folia` exports over 4 GB (a busy business can get
      there); test a > 4 GB export and restore.
- [ ] Confirm the ~0.5 MB per photo with real camera photos on the client's tablet.
- [ ] **Backup screens** (Settings → Backups): connect/disconnect Google account, back up
      now, restore (with "this replaces everything on this tablet" confirmation), password
      entered twice, clear warning: *forgotten password = backup cannot be recovered*.
- [ ] Gate it with `AccessPolicy` (`Permission.MANAGE_SETTINGS`) and log connect/backup/restore
      with `ActivityLogger`.
- [ ] **Client OK in writing**: backups put (encrypted) health data in Google Drive, which
      bends the "everything stays on the device" rule. Ley 1581 de 2012 consent/wording.
- [ ] Also offer **save to a file** (Storage Access Framework: USB, SD card) for businesses
      without a Google account.

### 2. Delivery to the client
- [ ] Release signing (keystore stored safely, not in git), versioning, R8 rules check for
      SQLCipher / Tink / Room in the release build.
- [ ] Install path: Play Console internal testing or private app, or a signed APK.
- [ ] Release notes: generate a changelog from the commits (they follow `docs/COMMITS.md`),
      e.g. with release-please, or write them by hand.
- [ ] Test on the client's actual tablet (camera, photo picker, performance).
- [ ] Short Spanish user guide + 1–2 h staff training.

### 3. Data and correctness
- [ ] **Purge job** for soft-deleted people and sessions: remove their rows and photo files
      after a grace period (and from future backups).
- [ ] Save the Mai demo state as a **test fixture** backup (`mai-demo.folia`, out of git).

### 4. UI polish
- [ ] Look at the **rose, slate and forest dark palettes** on screen (only teal was viewed).
- [ ] Re-check every screen on the **phone** (S25) layout after phases 3–6.
- [ ] Pinch-to-zoom and double-tap zoom in the photo carousel.
- [ ] Demo videos: typed text has no accents (adb limit); find a way (e.g. an IME that accepts
      Unicode from adb) before the next recording.

### 5. Later phases already agreed
- [ ] Optional 4-digit **PIN per employee** (`EmployeeVerifier`) and **roles**
      (`AccessPolicy`) — client decision pending; options are compared under *Employee
      identity and admin confirmation* below.
- [ ] **Custom profile fields** editor (tables exist since v2).
- [ ] Configurable **ID document types** (today CC, TI, CE, Passport).
- [ ] Trademark check of the name "Folia" before any public Play Store release.

## Ideas to explore

- **Per-company configuration**: wording ("clients" vs patients/members/students), which
  profile fields show, ID types, services seeded per business type. Replaces the removed
  Terminology setting; decide the shape before building.
- **Follow-up list**: sessions now have a follow-up date — a "due this week / overdue" list
  on Home, maybe a badge on the client card.
- **Before/after comparison**: side-by-side (or slider) view of a client's Antes/Después
  photos for the same service.
- **Client history export**: a PDF of a client's profile and sessions (to hand to the client
  or another professional), generated on the device.
- **Consent forms**: signed consent per procedure (signature pad), stored encrypted with the
  session.
- **Search and stats**: find sessions by service or date range; simple counts per service and
  per employee per month.
- **Branding**: business logo, bundled font choice; later one branded app per client (Gradle
  product flavors: own icon, name, preloaded profile).
- **Reminders**: notify staff on the tablet about follow-ups due today (no messaging to
  clients unless they ask for it — privacy).
- **Compliance review** with the client: Resolución 1995 de 1999 (clinical records retention)
  and Ley 1581 de 2012 — retention periods, what can be deleted, audit log export.

### Employee identity and admin confirmation
Today anyone at the tablet can pick any employee, and "Manage employees" on the lock screen
works without a session (`FoliaRoot.kt`, `LockedEmployeesRoute`). How should Folia check who is
who, and who may do admin work? Not decided; needs the client. Everything below plugs into the
existing seams (`EmployeeVerifier` for identity, `AccessPolicy` for admin), so screens don't
change.

**Per-employee biometrics are not possible.** Android never gives apps fingerprints or face data
and apps can't enroll them. `BiometricPrompt` only answers "a finger enrolled on this tablet
matched", never *whose*. On a shared tablet it can't tell Laura from the doctor. Building our own
face recognition would mean storing biometric data, which Ley 1581 treats as *sensitive data*
(explicit consent, extra protection, liability). Not worth it.

**PIN.** 4–6 digits per employee, stored as a salted slow hash (never the PIN), with a lockout
after repeated misses. Same safeguards in every option that uses a PIN.

**Rotating code (TOTP, scan a QR once).** At employee creation, show a QR (`otpauth://`) to scan
with Google/Microsoft Authenticator on the employee's own phone; at the picker, tap your name and
type the 6-digit code (RFC 6238, 30 s). Details:
- secret in the encrypted DB, so it's in backups. Restoring an older backup brings back the
  old secrets, so a code reset after a lost phone is undone; reset again after a restore;
- accept ±1 time step for clock drift;
- replay rule: store the last accepted time step per employee and reject any step ≤ it. This
  also stops replay if someone sets the tablet clock back;
- lockout after repeated misses; an admin can reset an employee's code (new QR);
- needs the tablet clock correct (network time).

Friction is the weak spot: auto-lock defaults to 5 minutes (choices 1–15), so getting a phone
out at every unlock (maybe with gloves on) is very annoying. And picking your name isn't a
factor, so a code alone is one check, not MFA.

| Option | How | What it protects | Daily friction | Effort |
|---|---|---|---|---|
| A. PIN only | PIN at every unlock | A coworker who doesn't know your PIN | Low | ~8–12 h |
| B. Rotating code only | Code at every unlock | Needs your phone every time | Very high | ~12–18 h |
| **C. Code once per shift, then PIN** | Code at the first unlock of the day, PIN after | Only people who entered their code today can be picked; a leaked PIN works only on days you're at work | Low after the first | ~18–24 h |
| D. C + device lock to open Folia | Device screen lock/fingerprint, then C | As C, plus the tablet itself is locked | Low | +4–6 h |

Option C is not "two checks" on every unlock: after the morning code, re-unlocks are PIN only,
so a coworker who has seen your PIN can still act as you for the rest of that shift, as in A.
What C adds over A is that the leaked PIN is useless on days you haven't entered your code.

**Always require the stronger check (admin confirmation, below) for sensitive actions:**
- add, edit or deactivate employees, and reset an employee's PIN or code;
- **export** a backup (a `.folia` file is the whole database leaving the device, sealed with
  whatever password the person at the tablet picks) and **restore** one;
- connecting Google Drive, changing roles, deleting clients.

"Manage employees" on the lock screen must move behind this check. First run (no employees yet)
still needs a way in; the device-lock confirmation covers it.

**Admin = the tablet's owner, confirmed by the device's own lock.** Instead of an admin role or
password inside Folia, admin operations ask Android to confirm the tablet's screen lock (PIN,
pattern, password or enrolled fingerprint). Folia never sees the credential, only yes/no. The
most sensitive secrets (e.g. the saved password for nightly Drive backups) can sit behind a
Keystore key that needs that confirmation. A new `AccessPolicy` implementation.

Android versions (`minSdk` is 26):
- `BiometricPrompt` with `DEVICE_CREDENTIAL` alone needs API 30+; `BIOMETRIC_STRONG |
  DEVICE_CREDENTIAL` fails on API 28–29; `setUserAuthenticationParameters` (a key that
  accepts the device credential) is API 30+.
- So either raise `minSdk` to 30 for this (check the client's real tablets first), or add an
  API 26–29 path: a time-bound key plus the system's confirm-credential screen
  (`KeyguardManager.createConfirmDeviceCredentialIntent`). Estimate ~6–10 h on API 30+, plus
  ~4–6 h for the older path; with option C, ~25–38 h total.

Key invalidation, pick one explicitly:
- **Fingerprint or device PIN** (simplest): the key is invalidated if the screen lock is
  removed, but *not* when a new fingerprint is enrolled. Acceptable, because enrolling needs
  the device PIN anyway.
- **Biometric only**: also invalidated on a new enrollment; the owner then re-enters the
  Drive backup password.

**It is only secure if Android itself never sits unlocked in staff hands.** "Only the owner
knows the tablet's PIN; staff use Folia's lock" means Android must not lock during the day, yet
Android locks on screen timeout and Folia doesn't keep the screen on today. How to keep it
awake, and the cost:
- Folia keeps the screen on while it is in front (`FLAG_KEEP_SCREEN_ON`): no setup, but the
  screen never sleeps while Folia is open (battery, burn-in; Folia's own auto-lock still
  locks the session);
- the developer option "Stay awake while charging": no code, but needs developer options on
  and the tablet always plugged in;
- staff learn the device PIN: breaks the admin model. Not an option.

An unlocked Android in staff hands also means anyone can leave Folia and go to Settings →
Apps → Folia → **Clear storage / Uninstall**. That wipes every client record without the
owner. Until backups ship (Drive or a local file), that is total data loss. They can also
change the date and time (hence the replay rule above). So keeping Android unlocked needs one
of these:
- **App pinning** (no provisioning, the middle step): Folia calls `startLockTask()` without
  being device owner, Android asks to pin the screen, and with "Ask for PIN before unpinning"
  on, leaving Folia needs the owner's PIN. To check on the Samsung tablets: the setting ("Pin
  windows") is off by default, and the system photo picker must still open while pinned;
- **Kiosk mode** (stronger, later): make Folia the Android Enterprise device-owner app
  (`DevicePolicyManager`, lock task): the tablet runs only Folia, no settings or status bar.
  Needs factory-reset provisioning; for dedicated clinic tablets.

Also required:
- only the owner's fingerprints are enrolled (staff can't add theirs: enrolling needs the PIN);
- the tablet has a secure screen lock (Folia detects "None/Swipe" and asks the owner to set
  one);
- the owner unlocks the tablet once after every restart (app data stays encrypted until then).

**Recommendation:** option C for staff, the device lock for admin, and app pinning so Android is
never open in staff hands. Ship backups before or with this.

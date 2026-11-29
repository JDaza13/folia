# Folia — to do and ideas to explore

Working list. **To do** = decided, waiting to be built. **Ideas** = worth exploring, not decided;
talk to the client before building. Move items to `PRODUCT.md` once they are specced, and
delete them here when done.

## To do

### 1. Google Drive backups
The encrypted `.folia` engine is done (`data/backup/BackupManager.kt`, format in
`core/backup/BackupFormat.kt`); Drive only moves the same stream.
- [ ] **Google sign-in** with Credential Manager + the Drive REST API, scope **`drive.file`
      only** (the app sees just the files it created). Broader scopes need Google's security
      review (weeks). Needs a Google Cloud project, OAuth consent screen and the app's SHA-1s
      (debug + release keystores).
- [ ] **Upload**: `BackupManager.export()` straight into a resumable Drive upload (no full copy
      on disk), into a "Folia backups" folder. Name: `<business> <yyyy-MM-dd HH.mm>.folia`.
- [ ] **List and download**: show Drive backups (date, size, schema version from
      `BackupManager.inspect()`), download into `restore()`.
- [ ] **Retention**: keep the last N backups (e.g. 14), delete older ones the app created.
- [ ] **Nightly automatic backup** with WorkManager (charging + unmetered network), using a
      password stored only as a Keystore-wrapped secret; show "last backup: …" in Settings.
- [ ] **Backup screens** (Settings → Backups): connect/disconnect Google account, back up
      now, restore (with "this replaces everything on this tablet" confirmation), password
      entered twice, clear warning: *forgotten password = backup cannot be recovered*.
- [ ] Gate it with `AccessPolicy` (`Permission.MANAGE_SETTINGS`) and log connect/backup/restore
      with `ActivityLogger`.
- [ ] **Client OK in writing**: backups put (encrypted) health data in Google Drive, which
      bends the "everything stays on the device" rule. Ley 1581 de 2012 consent/wording.
- [ ] Also offer **save to a file** (Storage Access Framework: USB, SD card) for clinics
      without a Google account.

### 2. Delivery to the client
- [ ] Release signing (keystore stored safely, not in git), versioning, R8 rules check for
      SQLCipher / Tink / Room in the release build.
- [ ] Install path: Play Console internal testing or private app, or a signed APK.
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
Today anyone at the tablet can pick any employee. How should Folia check who is who, and who may
do admin work? Not decided; needs the client. Everything below plugs into the existing seams
(`EmployeeVerifier` for identity, `AccessPolicy` for admin), so screens don't change.

**Per-employee biometrics are not possible.** Android never gives apps fingerprints or face data
and apps can't enroll them. `BiometricPrompt` only answers "a finger enrolled on this tablet
matched", never *whose*. On a shared tablet it can't tell Laura from the doctor. Building our own
face recognition would mean storing biometric data, which Ley 1581 treats as *sensitive data*
(explicit consent, extra protection, liability). Not worth it.

**Rotating code (TOTP, scan a QR once).** At employee creation, show a QR (`otpauth://`) to scan
with Google/Microsoft Authenticator on the employee's own phone; at the picker, tap your name and
type the 6-digit code (RFC 6238, 30 s). Details: secret in the encrypted DB (so it's in backups),
accept ±1 step for clock drift, reject a code already used, short lockout after repeated
misses, admin can reset an employee's code (new QR). Needs the tablet clock correct (network
time). Weak spot is friction: with a 15-min auto-lock, getting a phone out every unlock (maybe
with gloves on) is annoying, and picking your name isn't a factor, so a code alone is one
check, not MFA.

| Option | How | Security | Daily friction | Effort |
|---|---|---|---|---|
| A. PIN only | 4–6 digits per employee | OK against coworkers | Low | ~8–12 h |
| B. Rotating code only | Code at every unlock | Strong (needs their phone) | High | ~12–18 h |
| **C. Code once per shift, then PIN** | Code at the first unlock of the day, PIN for re-unlocks | Strong, two checks | Low after the first | ~18–24 h |
| D. C + tablet lock to open the app | Device screen lock/fingerprint, then C | Strongest | Low | +4–6 h |

Whatever the option, always ask for the stronger check before sensitive actions: restore,
connecting Google Drive, changing roles, deleting clients.

**Admin = the tablet's owner, confirmed by the device's own lock.** Instead of an admin role or
password inside Folia, admin operations ask Android to confirm the tablet's screen lock (PIN,
pattern, password or enrolled fingerprint) via `BiometricPrompt` with `DEVICE_CREDENTIAL`. Folia
never sees the credential, only yes/no. The most sensitive secrets (e.g. the saved password for
nightly Drive backups) can sit behind a Keystore key that requires that confirmation and is
invalidated if someone enrolls a new fingerprint or removes the screen lock. A new
`AccessPolicy` implementation. ~6–10 h; with option C, ~25–32 h total.

It is only secure if:
- only the owner knows the tablet's screen-lock PIN (staff use Folia's lock, not Android's; keep
  the tablet on and charging during the day),
- only the owner's fingerprints are enrolled (staff can't add theirs: enrolling needs the PIN),
- the tablet has a secure screen lock (Folia detects "None/Swipe" and asks the owner to set one),
- the owner unlocks the tablet once after every restart (app data stays encrypted until then).

**Recommendation:** option C for staff + the device lock for admin.

**Later, kiosk mode:** make Folia the Android Enterprise device-owner app (`DevicePolicyManager`,
lock task mode): the tablet runs only Folia, no settings or status bar. Needs factory-reset
provisioning; consider for dedicated clinic tablets.

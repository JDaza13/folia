# Folia

Keep the history of the people you serve — sessions with services, observations and photos on a timeline — on a shared
Android device. Built for any business that tracks client history (clinics, studios, gyms,
schools); each installation is themed and worded for its business.

**Status:** proof of concept, phases 1–5.

## What works now
- Encrypted on-device storage (SQLCipher, key protected by the Android Keystore)
- Employees: add, edit, deactivate (never deleted)
- Employee picker as the lock screen; everything done afterwards is attributed to that employee
- Auto-lock after inactivity (configurable) and when the app leaves the foreground
- Business profile: name, theme preset, light/dark appearance, terminology (Patients / Clients / Members / Students)
- English and Spanish interface, switchable in the app
- Screenshots and recent-apps previews blocked; OS backups disabled
- People: list with search by name or ID (accent-insensitive), new/edit form with required and
  optional fields, profile with computed age, allergies and emergency contact; delete with undo
- Sessions timeline per person: services picked from the business's own catalog (or a one-off),
  observations, follow-up date, photos marked before/after (in-app camera or system photo
  picker); drafts that survive the auto-lock; gallery by month with a filter by service;
  photos encrypted on the device
- Service catalog in Settings: add, rename, reorder, deactivate
- Pinned remark on a person's profile
- Optional profile photos for employees and people

## Build
Requirements: Android Studio Ladybug (2024.2) or newer, JDK 17+, Android SDK 35.

```
./gradlew assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` on a device or emulator (Android 8.0+).

See `CLAUDE.md` for architecture notes and the roadmap.

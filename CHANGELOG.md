# Changelog

## 0.0.0-base

The starting point for Savah. A copy of the earlier automation app, renamed and trimmed.

- Renamed: app name Savah, package and application ID `savah.assistant`, backup files `.svx`.
- New logo and icons: adaptive launcher icon, themed (monochrome) icon, splash and notification icons.
- Removed: the website and its server code, terms and policies screens, accounts and Google sign-in, the in-app updater,
  the old mascot and branding, the repository workflows, and the `INTERNET` and `REQUEST_INSTALL_PACKAGES` permissions.
  The app no longer uses the network at all.
- Release signing no longer reads the old key vault. See `app/build.gradle.kts` for the new optional setup.
- Added: `WRITE_SECURE_SETTINGS`, `PACKAGE_USAGE_STATS`, `READ_LOGS` and `DUMP` in the manifest, and `scripts/setup_adb.*`
  to grant them and the other special permissions over ADB.
- Checked: backup, schedule and notification-rule reference checks pass (18, 43 and 45 checks).

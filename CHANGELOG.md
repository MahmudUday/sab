# Changelog

## CI maintenance — 14 December 2026
- Removed the unnecessary Foojay toolchain resolver plugin from Gradle settings; CI already provisions JDK 21 directly.
- Fixed the release build startup failure caused by resolving the unavailable Foojay plugin.
- No app data, signing key, package identity, or Supabase configuration changed.


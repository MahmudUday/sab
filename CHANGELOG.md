# Changelog

## CI maintenance — 14 December 2026
- Removed the unnecessary Foojay toolchain resolver plugin from Gradle settings; CI already provisions JDK 21 directly.
- Fixed the release build startup failure caused by resolving the unavailable Foojay plugin.
- No app data, signing key, package identity, or Supabase configuration changed.


## Phase 5 audit — 14 December 2026
- Employee profile employment timeline now collects its StateFlow with lifecycle awareness, avoiding unnecessary UI collection while the profile is stopped.
- Kept the existing timeline data source and rendering unchanged; no database or cloud schema changes.

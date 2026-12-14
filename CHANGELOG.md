# Changelog

## CI maintenance — 14 December 2026
- Removed the unnecessary Foojay toolchain resolver plugin from Gradle settings; CI already provisions JDK 21 directly.
- Fixed the release build startup failure caused by resolving the unavailable Foojay plugin.
- No app data, signing key, package identity, or Supabase configuration changed.


## Phase 5 audit — 14 December 2026
- Employee profile employment timeline now collects its StateFlow with lifecycle awareness, avoiding unnecessary UI collection while the profile is stopped.
- Kept the existing timeline data source and rendering unchanged; no database or cloud schema changes.

## Security and final-audit hardening — 14 December 2026
- Moved first-owner bootstrap's SECURITY DEFINER implementation into the non-exposed private schema with an empty search_path; the public PostgREST RPC is now an invoker-only wrapper.
- Verified the existing Owner can call the bootstrap RPC and confirmed the related SECURITY DEFINER advisor warning is cleared.
- In-app updater now removes an unfinished DownloadManager job if the Settings screen is closed or its download coroutine is cancelled.
- CI now runs the complete JVM unit-test suite instead of a manually selected subset and no longer cancels an active build when another commit is pushed.
- Supabase leaked-password protection remains plan-gated (Pro+); no unsafe SQL or client-side workaround was added on the Free plan.

## Final release preparation — 14 December 2026
- Completed the five-phase app audit and final regression review.
- Re-ran the complete JVM unit-test suite successfully in CI.
- Re-verified permanent APK signing certificate, package identity, version-code guard, Settings-only in-app updater, and installer permission.
- Accepted the remaining Supabase Free-plan leaked-password-protection warning; no Pro upgrade or workaround is included.
- Preparing the final signed Release APK using the existing permanent upload key.

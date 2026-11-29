# Lume Gallery 17.0.0 — verified ordinary update

## Result

Release assembled successfully; 141 app tests passed without skips. Android Lint: 0 errors, 48 warnings. This is the ordinary il.luma.gallery package, versionCode 17 / versionName 17.0.0, not the preview package. The manifest is not debuggable and the signing certificate matches prior official APKs.

## Changes and checks

MediaRecycle queries the real device trash with MATCH_ONLY, preserves original storage volumes and provider expiry, validates item URIs and limits batches to 2000. RecycleController asks Android for consent and verifies state afterwards; no local hide-list is used. Canceled/unknown/unverified outcomes do not count as success. Requests survive saved Activity state. The bin displays images/videos, selection and pinned restore/permanent-delete actions, with an independent cleanup-backup tab and a read-only preview.

Twenty-three added tests cover real-provider-state query semantics; missing/unknown/present/trash distinction; URI/batch validation; cancellation; unsuccessful and partial approved operations; trash/restore/delete transitions; saved requests; observer refresh; accessible bin layout; legacy/private backup separation; path containment; actual file backup/delete/restore; failed-copy retention; duplicate avoidance; private-copy deletion without deleting a remaining source; atomic metadata; and canceled/interrupted cleanup before deletion. All prior 118 app tests, including people/place and editor regressions, pass.

The SAF backup path uses byte/digest verification, atomic metadata and explicit deleted state. Identical originals are not duplicated on restore. Failed restores retain the only good backup, and interrupted copies/digests stop before source deletion. Existing backups remain available. Main-library queries are refreshed from MediaStore changes and after consent.

A local Robolectric 4.14.1 native SQLite JNI crash on JDK21 was isolated to the test runtime. The completed local run used the supported LEGACY SQLite test mode through an external init script, while pixel/UI tests retained native graphics and isolated class JVMs. No assertions were disabled or skipped; the production database code was not changed. Repository CI retains its existing native mode. Test media and filesystem files are synthetic; no user photos or signing material are committed.

Signature verified; ZIP 16KB alignment passed, and all three ARM64 native ELF LOAD segments have at least 16KB alignment. Packaged MediaPipe factory still invokes upstream TasksStatsDummyLogger instead of remote ProtoLogger.

## Artifact

File: `LumeGallery-v17.0.0.apk`  
Bytes: 135463798  
SHA-256: `8b76e7651de8763674d44381c0a21e8d5ef2636c89dfaa8bb843b820a80aa332`  
Certificate SHA-256: `79f748d439cfe5c39ca391d7ca146a85d6d84666b4114d45a8cc698b5877fcb7`

## Limits

No physical-device run is claimed. OnePlus media-provider prompts, trash thumbnail/video access, Android partial-photo grants, SD-card behavior, automatic expiry, model accuracy and hardware codecs require phone testing. Mock providers validate app logic and real private test files validate backup bytes; they do not replace device MediaProvider validation. Android decides which trash rows the app can access. The private backup tab is not Android trash; old uncertain backups may coexist with a source. Source media is not uploaded and screenshot/vault policies remain unchanged.

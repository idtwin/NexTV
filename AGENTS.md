# NexTV — Project Standing Rules

Project: **NexTV** (Native Android TV / Google TV app, root package `com.nextv`)

## Standing Rules

- **Scope**: Native Android TV / Google TV app combining Live IPTV (Xtream Codes, M3U, XMLTV EPG) with Real-Debrid + TMDB + BYO Stremio-protocol add-ons. Strictly bring-your-own-sources; never hardcode copyrighted streams, private trackers, sample logins, or pirated add-ons (use mock fixtures in tests).
- **Manifest requirements**: `android.intent.category.LEANBACK_LAUNCHER`, `android.hardware.touchscreen` (`android:required="false"`), and `android.software.leanback` (`android:required="true"`).
- **Structure**: Single Gradle app module using package boundaries `core/`, `data/`, `player/`, `ui/`, and `feature/`.
- **UI**: Jetpack Compose for TV (`androidx.tv:tv-material:1.1.0`, `androidx.tv:tv-foundation:1.0.0`) with dark Material 3 styling.
- **Video**: Media3 `1.11.1` (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-ui-compose-material3`, `media3-common-ktx`). Do not wrap legacy `PlayerView` in `AndroidView`.
- **Local DB**: Room `2.8.5` (`androidx.room:room-*` via KSP). Stream-parse M3U and XMLTV on `Dispatchers.IO`; never load full XMLTV trees into RAM.
- **Networking & Images**: Ktor Client `3.6.2` (lenient `kotlinx.serialization` JSON) and Coil 3 (`3.7.0`, bounded cache for low-RAM TV hardware).
- **DI**: Dagger Hilt `2.60.1` + `androidx.hilt:hilt-*:1.4.0` via KSP (no KAPT; requires AGP 9.0.0+).
- **Secrets**: `androidx.datastore:datastore-*:1.3.0` + `androidx.datastore:datastore-tink:1.3.0` (`AeadSerializer` or `StreamingAead`). Never use `EncryptedSharedPreferences`, `MasterKey`, or `androidx.security:security-crypto`.
- **Multi-Profile IPTV & Room v5**: `VaultSecrets` stores `iptvProfiles` (`IptvProfileSecret` with `extraXmltvUrls`, `epgTimeOffsetMinutes`, `enabled`) and `activeIptvProfileId` (`null` = All Enabled Profiles), auto-migrating legacy single-source credentials. `NexTVDatabase` v5 adds explicit non-destructive `MIGRATION_4_5` (`iptv_sources.profileId`/`epgOffsetMinutes`, `categories.isHidden`, `channels.customName`/`customNumber`/`customEpgChannelId`, `addons.catalogsJson`); re-syncs must preserve all user customizations (`isFavorite`, `isHidden`, `customName`, `customNumber`, `customEpgChannelId`, `sortOrder`).
- **LAN Web Companion (`core/pairing`)**: `LocalPairingServer` serves a dark computer PIN login page at `GET /`, direct QR login at `GET /?token=<PIN>`, and `HttpOnly; SameSite=Strict` session cookies via `POST /api/auth/login`. Every `/api/*` and `POST /save` route must return HTTP `401` without valid auth; Stremio account import credentials stay strictly ephemeral in memory, and responses must never echo saved passwords, tokens, API keys, or raw credentialed/stream URLs.
- **TV UX & Quality**: Every interactive control must work with a 5-way D-pad (Up/Down/Left/Right/Select/Back) with a clearly visible focus highlight. Always run `./gradlew testDebugUnitTest assembleDebug` before claiming a task done, keep diffs scoped to the active phase, and never commit keystores or secrets.

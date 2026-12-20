# Sonica

An open-source **Plexamp alternative for Android**, targeting **Android 17 (API 37)** with Jetpack Compose and AndroidX Media3.

## Requirements
- **Active Plex Pass** subscription (verified on sign-in)
- Plex Media Server with **Sonic Analysis** and **Loudness Analysis** enabled on your music library
- Android 8.0+ (API 26+), compiled and targeted against **Android 17 (API 37)**

## Highlights
- **Plex Sonic Analysis Suite (`Sonic Lab`)**
  - **Sonic Adventure**: Multi-stop (2–5 waypoints) sonic path builder using `/library/sections/{id}/computePath`
  - **Sonically Similar Tracks & Albums**: Live similarity explorer via `/library/metadata/{ratingKey}/nearest` with adjustable max-distance slider & artist filters
  - **Sonic Mix Builder**: Multi-seed sonic mix generator interleaving `/nearest` neighborhoods
  - **Sonic Stations & Track/Artist Radio**: Server-side continuous `/playQueues`
- **Animated Album Art**
  - Auto-resolves Apple Music `editorialVideo` (`motionDetailTall` & `motionDetailSquare` HLS streams) matched to your Plex albums
  - SQLite metadata cache with hit/miss TTL, smooth crossfade over static Plex art, and Wi-Fi-only toggle
- **Audiophile Media3 Audio Engine**
  - **Gapless Playback** for consecutive album tracks
  - **EBU R128 Loudness Leveling** (`Track` / `Album` / `Off`) via a custom real-time PCM `LoudnessAudioProcessor` with true-peak clipping protection
  - **Sweet Fades** using Plex `startRamp` / `endRamp` telemetry and dual-player equal-power crossfade
- **Now Playing, Synced Lyrics & Android Auto**
  - Dynamic artwork color extraction (`Palette`)
  - Time-synced `.lrc` (and plain `.txt`) lyrics fetched from Plex `/library/streams/{id}` with tap-to-seek
  - `MediaLibraryService` exposing Recently Added, Sonic Stations, Playlists, and Artists directly to **Android Auto** and system media controls

## Building
```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

# 3D Player

An offline Android video player for phones and tablets running Android 8.0 or later. It combines the two eyes of a stereoscopic video on the GPU for viewing with colored glasses on a regular display. No account or internet permission is required.

## Watch a movie

1. Choose **Open video**, use Android's **Open with** menu, or select **Add folder / USB**. Android's file picker must expose the USB drive. **Scan device** optionally requests permission to index videos from MediaStore.
2. Tap **3D**. Choose the input layout if Auto did not recognize it. With full SBS or full top/bottom each eye has its own full-size image. With half layouts each eye is compressed along the split axis. If circles look stretched, try the other variant.
3. Select your glasses. Use the L/R test under Settings to check lens colors. If depth appears inverted, try **Swap eyes**. Start with zero convergence and alignment, and stop viewing if it becomes uncomfortable.
4. Under **3D**, use **Format** for input, view and eye swap, **Glasses** for conversion and lens checks, **Depth** for alignment, and **Color** for image adjustments. Tap the current value to see all choices.
5. Open the overflow menu for **Video** (speed, fit and zoom), **Audio / CC** (tracks, subtitle files and volume) or **Tools** (brightness, control lock and picture-in-picture). External SRT, WebVTT and SSA/ASS styling depends on Media3. On short screens, **More** and **Previous** move through the current tab.

Tap to show or hide controls, double-tap either side to skip ten seconds, drag sideways to seek, pinch to zoom or drag vertically for screen brightness (left) and volume (right). Space toggles playback. J and L seek ten seconds. Back unlocks controls, closes a panel or returns to the library.

The library stores references to files, favorites, resume positions and per-video settings in Room. The default glasses are stored in DataStore. Clearing history resets positions and recent activity while preserving favorites and library entries. Folder scans are snapshots. Rescan for new files. Temporary URI permissions can expire, in which case open the file again using the picker.

## Formats and limits

| Input | Behavior |
| --- | --- |
| Full and half SBS, full and half top/bottom | Glasses, either eye alone or original picture |
| Existing anaglyph and ordinary 2D | Original picture |
| HDR | Original playback when supported by the device |
| Red/cyan glasses | Dubois, color, half color, grayscale |
| Green/magenta and amber/blue | Color or grayscale |

Saved manual layouts take priority. Auto reads Media3 stereo metadata, then checks filename tokens such as HSBS, FSBS, HOU, FTAB and Anaglyph. Dimensions help disambiguate tagged layouts. Dimensions alone only produce a suggestion.

The app uses Media3 extractors and Android platform decoders. Common candidates include MP4/M4V, compatible MOV, MKV, WebM and MPEG-TS. AVC, HEVC, VP8, VP9, AV1, AAC, MP3, FLAC, Vorbis, Opus and Dolby audio support varies by container, Android version and device. Check the **packed** resolution against decoder limits. A full SBS file containing two 1080p eyes is 3840×1080.

No MVC, separate eye streams, spherical projection, frame-sequential decoding, network sources, protected video conversion or synthetic 2D-to-3D conversion. A precombined anaglyph cannot be separated back into the original eyes.

## Build and verify

Use Android Studio or JDK 21 with Android SDK platform 36, platform-tools and build-tools 35.0.0. Configure ANDROID_HOME or local.properties. The wrapper pins Gradle 8.11.1.

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest
./gradlew connectedDebugAndroidTest
python3 tools/check_shader.py
```

The debug APK is in `app/build/outputs/apk/debug/`. Device tests require an attached device or emulator. Shader checks run independently on Linux with Python 3.10+ and Mesa EGL. They compile and execute the same GLSL used in the app and compare rendered pixels for both layouts. CI defines phone and tablet emulator jobs.

For production, supply the absolute path in PLAYER_KEYSTORE and set PLAYER_STORE_PASSWORD, PLAYER_KEY_ALIAS and PLAYER_KEY_PASSWORD through a secure environment. Run `./gradlew assembleRelease bundleRelease`. Without those variables the release artifacts are unsigned. Never commit signing keys.

## Architecture

A single Android application module groups the code by feature and subsystem. Hilt supplies the library and playback controller. A MediaSessionService owns ExoPlayer, with a MediaController connection and a shared in-process controller for the player view and stereo controls. A Compose activity uses a ViewModel for library state. Available window width determines navigation, grid density and the settings panel position.

StereoRenderer uses Media3 GlEffect and BaseGlShaderProgram. Each output pixel samples the two packed eye regions with half-texel borders. Uniform updates adjust convergence, vertical alignment, color and eye order. Layout changes reconfigure the output size. The Dubois matrix operates on linearized SDR samples. The shader preserves timestamps and the player overlays subtitles after conversion. Keep Media3 modules at the same version and rerun rendering checks on upgrades.

See [device validation](docs/validation.md) before publishing. MIT license.

# Sport App

Android sports tracking app built with Jetpack Compose. Features include camera-based pose detection (ML Kit), data persistence (Room), and statistics charts (MPAndroidChart).

## Race timing

The Race tab uses the back camera and ML Kit's accurate pose detector to time a runner across a
vertical finish line in the centre of the preview.

- **Auto mode** saves a split when the runner's torso crosses the line in the same direction as
  the first finish of the session. Walking back to the start is ignored, and stopping the session
  does not create a near-zero record for the unfinished lap.
- **Manual mode** saves only when you press **Save & next** or **Stop**.
- Crossing times use the camera frame timestamp (not the slower pose-inference callback time) and
  are interpolated between the frames around the line, instead of being rounded to the frame rate.
- Landmark positions are normalised by the rotated (upright) frame size, low-confidence landmarks
  and jitter around the line are filtered out, and each crossing needs consecutive frames before
  it is accepted.
- The mode and distance are locked while a session is running so every split uses the same setup.

Run the unit tests for the detection logic with `gradlew.bat :app:testDebugUnitTest`.

## Camera AR area measure (mm / cm)

**Dashboard → Measure Area (camera · cm/mm)** measures the real-world size of a flat object or
area without asking for a reference object or any dimensions:

1. Point the camera at a flat surface and move the phone slowly until ARCore detects the surface.
2. Tap around the boundary (at least 3 corners). A live polygon, edge lengths, size and area are
   drawn over the camera preview.
3. Use **Undo** / **Clear** to correct points.

ARCore derives metric scale automatically from camera motion, so results are shown directly in
**mm / cm / cm² / m²** (for example `12.5 cm`, `1,250.0 cm²`, `2.00 m²`) — never in pixels.
Polygon area is computed in 3D with the Newell method, so horizontal, vertical and tilted surfaces
are supported, and the bounding size (two side lengths) is shown for 3+ corners.

This mode requires a device supported by Google Play Services for AR (ARCore). If ARCore is
missing or unsupported the screen explains the issue and GPS field measurement remains available.

## GPS field area measure (m²)

**Dashboard → Measure Field Area (GPS loop)** measures the size of a field or any enclosed area without
typing a single distance:

1. Stand at a corner of the boundary and tap **Start measuring**.
2. Walk or run once around the boundary. A live path is drawn and the enclosed area and perimeter
   update automatically after every accepted GPS fix.
3. Return to the green start marker (the screen confirms when the loop is closed) and tap **Finish**.

The area is computed with the shoelace formula on GPS points projected to a local metre grid.
Fixes with poor accuracy (> 20 m), tiny movements (< 2 m), stale fixes and impossible GPS jumps are
filtered out so they do not distort the result. Pausing, switching tabs or backgrounding the app
stops GPS updates; the measurement can be resumed later. Results show m², or hectares for large
areas, together with the perimeter, distance walked and current GPS accuracy.

## Prerequisites

- JDK 17+
- Android Studio (with Android SDK 34) or Android SDK command-line tools
- Set `ANDROID_HOME` or keep `local.properties` with your SDK path, e.g. `sdk.dir=C\:\\Users\\<user>\\AppData\\Local\\Android\\Sdk`

## Build

### Debug APK

```bash
# Windows
gradlew.bat assembleDebug

# macOS / Linux
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

The debug APK is signed automatically with the debug keystore
(`~/.android/debug.keystore`), so it can be installed directly.

### Release APK (unsigned)

```bash
gradlew assembleRelease
./gradlew.bat assembleRelease
```

Output: `app/build/outputs/apk/release/app-release-unsigned.apk`

This APK is **not installable** until it is signed (see below).

## Sign the Release APK

### 1. Generate a keystore (once)

```bash
keytool -genkey -v -keystore sport-app-release.keystore \
  -alias sport-app -keyalg RSA -keysize 2048 -validity 10000
```

Keep the keystore and its password safe — you need them for every future
update, and losing them means you cannot update the app on the Play Store.

### 2. Configure Gradle signing

Add a signing config to `app/build.gradle.kts`:

```kotlin
import java.util.Properties
import java.io.FileInputStream

val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("keystore.properties")
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

android {
    signingConfigs {
        create("release") {
            storeFile = file(keystoreProperties["storeFile"] as String? ?: "")
            storePassword = keystoreProperties["storePassword"] as String? ?: ""
            keyAlias = keystoreProperties["keyAlias"] as String? ?: ""
            keyPassword = keystoreProperties["keyPassword"] as String? ?: ""
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
        }
    }
}
```

Create `keystore.properties` in the project root (do **not** commit it to
version control — add it to `.gitignore`):

```properties
storeFile=../sport-app-release.keystore
storePassword=your-store-password
keyAlias=sport-app
keyPassword=your-key-password
```

### Set `JAVA_HOME` to your JDK 17 install:
   - **Windows (PowerShell):**
     ```powershell
     $env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot"
     ```
   - **Windows (cmd):**
     ```bat
     set JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot
     ```
   - **macOS / Linux:**
     ```bash
     export JAVA_HOME=$(/usr/libexec/java_home -v 17)
     ```

### 3. Build the signed APK

```bash
./gradlew.bat assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`

```bash
adb install app/build/outputs/apk/release/app-release.apk

### Alternative: sign manually with apksigner

If you prefer not to touch the Gradle build, sign the unsigned APK directly:

```bash
apksigner sign --ks sport-app-release.keystore \
  --ks-key-alias sport-app \
  --out app-release-signed.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk

# verify
apksigner verify --print-certs app-release-signed.apk
```

`apksigner` is located in `$ANDROID_HOME/build-tools/<version>/apksigner(.bat)`.

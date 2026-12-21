# Color Pencil Escape — Think • Move • Escape

Native Android game (Java, no game-engine dependency). Package `com.colorpencil.escape`, minSdk 23, targetSdk 34.

## 1. Verify the puzzle engine (no Android needed, JDK 17+)
```
java tools/Compile.java
java -cp build/engine-classes EngineTest
```
Checks collision rules, deadlock detection, greedy-vs-exhaustive solver agreement on 3000 random boards,
and for ALL 1000 levels: solvable, solution replays with the real rules, every hint is a legal move that
finishes the level, deterministic generation, reward 10..70, difficulty rising per tier, wheel odds.

## 2. Debug APK
Requirements: Android Studio Koala+ (or JDK 17 + Android SDK 34 + Gradle 8.7).
```
gradle wrapper --gradle-version 8.7      # once (or just open the folder in Android Studio)
./gradlew assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk      (adb install -r app-debug.apk)
```

## 3. Release APK / AAB
1. Create a keystore: `keytool -genkey -v -keystore release.jks -alias cpe -keyalg RSA -keysize 2048 -validity 10000`
2. Put real IDs + signing in `~/.gradle/gradle.properties` (never commit it):
```
KEYSTORE_FILE=/path/release.jks
KEYSTORE_PASSWORD=...
KEY_ALIAS=cpe
KEY_PASSWORD=...
ADMOB_APP_ID=ca-app-pub-XXXX~YYYY
ADMOB_REWARDED_ID=ca-app-pub-XXXX/ZZZZ
ADMOB_INTERSTITIAL_ID=ca-app-pub-XXXX/WWWW
PREMIUM_PRODUCT_ID=premium_monthly
PRIVACY_POLICY_URL=https://your.site/privacy
TERMS_URL=https://your.site/terms
```
3. `./gradlew assembleRelease` (APK) or `./gradlew bundleRelease` (AAB for Play Store).
Defaults in `gradle.properties` are Google's official TEST ad IDs.

## 4. Google Play setup (required for real subscriptions)
* Play Console > Monetize > Subscriptions: create product `premium_monthly`, base plan monthly, price ₹100.
* Upload a build to an internal-testing track, add licence testers, install from Play to test purchases.
* Billing only works for builds installed from Play; locally it shows an honest "unavailable" message.
* Server verification: the app trusts Play's purchase state and re-queries Play on every launch (expired/cancelled
  subscriptions are revoked). For tamper-proof checks add a backend that calls Google Play Developer API
  `purchases.subscriptionsv2.get` with the purchase token.
* AdMob: set audience / child-directed settings to match your Play Console target-age declaration; UMP consent form is included.

## Architecture
* `engine/` pure Java: `Board` (collision), `Solver` (validation/hints), `LevelGenerator` (reverse construction + validation), `Rewards`, `Themes`.
* `data/SaveManager` all persistence. `ads/AdManager`, `billing/BillingManager`, `audio/Sfx` (synthesised, no asset files).
* `ui/` programmatic screens: Splash, Home, Levels, Game, Complete+Wheel, Hint Center, Shop, Premium, Daily, Logic&Help, Guide, Settings, Pause, Failed, Progress.

# Duo: two-person chat with photos

Kotlin + Jetpack Compose (Material 3) Android app. Sign up with email, chat in real time, send photos
with filters, and customize how everything looks. Backend: Firebase Auth + Cloud Firestore (free Spark plan is enough).

## Features
- Email/password sign up, sign in, password reset
- Real-time 1:1 chat with everyone who signs up on the same Firebase project (built for two people)
- Photos from gallery or camera, with a full-screen editor: 12 filters (Vivid, Mono, Noir, Sepia, Vintage,
  Warm, Cool, Fade, Rose, Emerald, Invert), brightness/contrast/saturation/warmth sliders, rotate, caption
- Tap a photo to view full screen and save it to Pictures/Duo (Android 10+)
- Long-press a message to copy or delete it (delete works on your own messages)
- Customization: light/dark/system theme, wallpaper-based colors (Android 12+), pure black mode, accent color,
  bubble and text colors for both sides (presets + full HSV picker), bubble roundness, text size, font,
  chat wallpapers, timestamps on/off, enter-to-send, photo quality, avatar color, display name
- Offline: messages are cached locally and show "Sending…" until the server confirms

## 1. Firebase setup (one time, about 5 minutes)
1. Go to https://console.firebase.google.com and create a project (Analytics not needed).
2. **Build > Authentication > Get started > Email/Password > Enable.**
3. **Build > Firestore Database > Create database** (production mode, any region).
   Open the **Rules** tab, paste the contents of `firestore.rules`, and click **Publish**.
4. **Project settings > Your apps > Add app > Android**, package name `com.duochat.app`. Download `google-services.json`.

You then have two ways to give the app that config:
- **Baked in (easiest for the other person):** put `google-services.json` in `app/` before building, or add it as the
  GitHub secret `GOOGLE_SERVICES_JSON` (paste the whole file). The APK then works straight away.
- **At first launch:** build without it. On first launch, Duo asks for a setup code: paste the contents of
  `google-services.json` once. After that, **Settings > Invite someone** gives a short code the other person pastes instead.

## 2. Building the APK
### GitHub Actions (no local tools)
Push this folder to a GitHub repo. `.github/workflows/build-apk.yml` builds on every push to `main`, uploads the APK as an
artifact, and publishes it as a release called **latest**, so `https://github.com/<you>/<repo>/releases/latest` has a `Duo.apk` download link.

### Locally
JDK 17+ and Android Studio (or the Android SDK with `ANDROID_HOME` set), then:
```
./gradlew assembleRelease
```
Output: `app/build/outputs/apk/release/app-release.apk`.

## Gotchas
- **Signing key is committed** (`keystore/duochat.jks`, password `duochat`) so every build, from CI or from any machine,
  can install over the previous one. Keep the repo private, or replace it and set `DUO_KEYSTORE`, `DUO_KEYSTORE_PASSWORD`,
  `DUO_KEY_ALIAS` and `DUO_KEY_PASSWORD` env vars. Changing the key means uninstalling the old app first.
- **Photos live inside Firestore** as compressed JPEG (base64, kept under about 870 KB per message), not in Cloud Storage. Reason:
  new Firebase projects need the paid Blaze plan for Storage. The free Spark plan gives 1 GiB of Firestore storage, which is a few
  thousand photos. If you go Blaze, switching `ChatRepository.sendMessage` to Storage uploads is a small change.
- **No push notifications yet.** Messages arrive live while the app is open. Background notifications need FCM plus a
  Cloud Function to send them, and Cloud Functions also require Blaze.
- **Everyone on the Firebase project can see everyone's name and email** (the chat list shows all users). That's fine for two
  people. For more people you'd add contacts/invites.
- Sideloading needs "Install unknown apps" allowed for whatever app opens the APK (browser, Files).
- Android 8.0+ (minSdk 26).

## Project layout
```
app/src/main/java/com/duochat/app/
  DuoApp.kt, MainActivity.kt
  data/      AuthRepository, ChatRepository (Firestore), SettingsRepository (DataStore), FirebaseSetup, Models
  ui/        AppRoot (navigation), auth/, setup/, home/, chat/, photo/ (editor + filters), settings/, components/, theme/
  util/      ImageUtils (decode, rotate, filter, compress, save)
firestore.rules
.github/workflows/build-apk.yml
```

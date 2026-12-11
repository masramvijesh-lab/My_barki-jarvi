# JARVIS AI (com.jarvis.personalassistant)

Native Kotlin Android app. Debug APK: app/build/outputs/apk/debug/app-debug.apk

## Build with Android Studio (recommended)
1. Install Android Studio (free) and JDK 17 (bundled).
2. File > Open > select this JarvisAI folder. Wait for Gradle sync (first time downloads ~1 GB).
3. Build > Build Bundle(s) / APK(s) > Build APK(s). Click "locate" when done.
4. Copy app-debug.apk to the phone and install it.

## Build without a PC (GitHub Actions, free)
Push this folder to a GitHub repo. Actions > "Build Debug APK" > Run workflow.
Download the "jarvis-debug-apk" artifact when it finishes.

## After install
- Allow microphone, contacts and phone when asked.
- Notification access: Settings > Notifications > Device & app notifications > JARVIS AI.
  On Android 13+ sideloaded apps may need: App info > JARVIS AI > three dots > Allow restricted settings.
- Optional AI chat: tap "AI KEY", paste a free key from aistudio.google.com/apikey.

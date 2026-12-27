# Sanio Drama

Android TV app that opens the ARY Plus website (https://aryplus.tv/) with TV remote navigation.
The site's own player and ads are left as they are. This is not an official ARY app.

- Download: https://saniosoft.github.io/drama
- Arrows move between tiles, OK opens, Back goes back. In full screen: OK pauses, left and right skip 10 seconds, up or down opens the player buttons (quality, subtitles, speed, next episode).
- Needs Android 8 or newer. Brings its own web engine (Mozilla GeckoView, MPL 2.0).
- Main code: `app/src/main/java/com/saniotv/pk/AryPlusActivity.kt` and `app/src/main/assets/tvnav/nav.js`
- Build: `gradle assembleTvRelease` (Gradle 9.9, JDK 17 or newer, Android SDK 37.2)

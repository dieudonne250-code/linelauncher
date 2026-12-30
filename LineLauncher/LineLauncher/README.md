# Line Launcher

A minimal Android home screen in Kotlin and Jetpack Compose. Android 8.0 or newer.

## Get the APK

**Android Studio:** open this folder, let it sync, press Run with your phone connected.

**GitHub (no computer tools needed):** put the contents of this folder at the root of a new
repository, including the hidden `.github` folder. Open Actions > Build APK, then download the
`LineLauncher-debug` artifact and install the APK on your phone.
Each GitHub build is signed with a new debug key, so uninstall the old one before updating.

## Use

| Gesture | Result |
|---|---|
| Swipe up on home | App drawer |
| Swipe down at top of drawer, Back, or Home | Home |
| Long press or pinch in on home | Settings |

To make it your home screen: Settings > Set as default launcher.

## How the line art works

For each app: take the themed (monochrome) or foreground layer of the icon, remove any
background plate, trace the edges, and redraw them with one pen width. The conversion is in
`LineArt.kt`. Very detailed or photographic icons come out busier than simple ones.

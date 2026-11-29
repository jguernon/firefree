# FireFree — a clean home screen for Fire TV

FireFree replaces the Amazon Fire TV home screen with a calm, ad-free one:

- **Seasonal 4K photos** in the background with a slow Ken Burns zoom and pan, cross-fading every 40 s: snow and Christmas from late November, winter in January–February, thaw in March, spring blossoms, summer lakes and beaches, autumn colors (free [Unsplash](https://unsplash.com) photos searched by theme; ~100 images are kept on the device for offline use). Without an Unsplash key, Bing's daily UHD images are used instead.
- **Clock and date** (French), and a caption for each landscape
- **Search** — opens Fire TV's universal search (all services)
- **Continue watching** — the titles from Amazon's "Next up" row, with artwork from TMDB
- **Your apps in color** (their own TV banners), in a fixed order, on an animated wave that blurs the landscape behind it
- When the apps row is selected, "Continue watching" shrinks and the apps move up
- After 45 s without a key press, everything fades except the landscape and the clock
- The screen stays on while on the home screen (no sleep)

No root, no Gradle. Tested on a Fire TV Stick 4K Max (AFTKRT, Fire OS 8.1.8.6) and a Fire TV Stick 4K 1st gen (AFTMM, Fire OS 6.7.1.1).

## How it works

Fire OS ignores third-party home screens and won't let you disable Amazon's launcher without root.
FireFree uses an accessibility service (`Garde`) that covers Amazon's home screen the moment it appears
(the `com.amazon.tv.launcher.HOME_PRESSED` broadcast, plus the HomeActivity window event): first an
instant accessibility overlay, then the `Accueil` activity. Amazon's own rows are read through
accessibility to build "Continue watching"; opening a title or the search goes through Amazon's home
screen (accessibility click), and pressing Back brings FireFree back automatically.
**Sharing "Continue watching" between TVs** (same Amazon account): older Amazon launchers and Fire OS 6 don't
expose tile titles, so a TV that can read the row posts it to a tiny server on the home network
(`serveur/sync_reprendre.py`, Python standard library; `serveur/installer.sh` sets it up as a systemd user
service) and the other TVs fetch the newest list (`Synchro.SERVEUR`). Where tiles have no title, a title is
opened by its position in Amazon's row.
Each TV also notes what plays for more than a minute (`Ecoute`, a notification listener reading media
sessions): Prime Video only announces its title ID, which the server turns into a title from the public
Prime Video page; those titles lead "Continue watching" on every TV and reopen the show in Prime Video
(Resume button at the right episode). Netflix announces no title to the system, but it speaks the selected
title to a screen reader: `Garde` declares spoken feedback and `Voix`, a silent text-to-speech engine set as
the default, receives what Netflix would say; the title selected right before playback is the one noted.
Each tile shows the app's real Google Play icon (fetched and cached by the home server).
The "Accueil Amazon" tile leaves Amazon's home screen alone for 5 minutes (Alexa, Appstore…).

**Fire OS 6** refuses third-party accessibility services, so there FireFree falls back to a `Veilleur` service:
it watches the `amazon.intent.action.HOME_PRESSED` broadcast and the system log (`READ_LOGS`, granted by the
installer) and covers with a `SYSTEM_ALERT_WINDOW` overlay. On Fire OS 6 there is no "Continue watching",
no search button (Amazon denies its search to other apps; the Alexa mic searches everything).

The cover-the-launcher approach was inspired by [FireFrame](https://github.com/dyascj/FireFrame); FireFree is an independent implementation.

## Build and install

Requirements: Android SDK (build-tools 35, platform android-35), JDK 17, `adb`.

```sh
mkdir -p .cache
# optional: a TMDB API key for "Continue watching" artwork
echo "YOUR_TMDB_KEY" > .cache/tmdb.key
# optional: a free Unsplash access key (unsplash.com/oauth/applications) for seasonal backgrounds
echo "YOUR_UNSPLASH_ACCESS_KEY" > .cache/unsplash.key
# a signing keystore
keytool -genkeypair -keystore .cache/debug.keystore -storepass android -alias androiddebugkey \
  -keypass android -keyalg RSA -dname "CN=FireFree"

app/build.sh                              # -> .cache/accueil.apk
./installer.sh 192.168.1.50               # IP of the Fire TV (ADB debugging on)
./installer.sh 192.168.1.50 --retirer     # uninstall, back to Amazon's home screen
```

On the Fire TV: Settings > My Fire TV > Developer options > ADB debugging (if the menu is missing,
click 7 times on the device name in My Fire TV > About), then accept the "Allow USB debugging" prompt.

The installer also disables sleep (`sleep_timeout 0`); Amazon's screensaver still runs inside other apps.

## Customizing

- App order: `Apps.FAVORIS`; hidden apps: `Apps.CACHEES`; Amazon apps are hidden except `Apps.AMAZON_GARDEES` (Prime Video, YouTube) (`app/src/ca/jg/accueil/Apps.java`)
- Slideshow timing: `Diaporama.DUREE`; idle fade: `Ecran.REPOS`
- Seasons and their searches: `Saisons.THEMES`; Bing fallback markets: `Photos.PAYS`

## Limits

- The Fire TV renders apps at 1080p; Fire OS ignored the app's request for a 4K display mode, so the 4K images are shown at 1080p.
- "Continue watching" only shows what Amazon puts in its row (Netflix doesn't share its progress).
- The source code (identifiers and comments) is in French.

Photos from [Unsplash](https://unsplash.com) (photographer credited on screen), or © their respective owners via Bing. App logos are trademarks of their owners.

---

FireFree by Jonathan Guernon

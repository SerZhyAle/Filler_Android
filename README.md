# Filler for Android

<!-- languages -->
Languages: English - [Русский](README_ru.md) - [Українська](README_uk.md) - [Deutsch](README_de.md) - [Italiano](README_it.md) - [Español](README_es.md) - [Français](README_fr.md) - [Português](README_pt.md) - [العربية](README_ar.md) - [हिन्दी](README_hi.md) - [বাংলা](README_bn.md) - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

Filler fills the free space of a storage device with temporary files and then deletes them again. You choose built-in
storage or a memory card, or a folder on it; Filler shows the free space it measured and the part it keeps free for the
system, writes up to the amount you confirm, with how much is written, the percentage and the time left in view, and
deletes every file it wrote - after a finished run, a stop, a write error, a restart or a removed memory card. Your own
files stay as they are. On the phone a fill also runs on a schedule: at a set start time and interval with the app closed, even after a
restart, keeping your chosen reserve free (1 GB by default), with every run listed in a history, plus a resizable home-screen widget showing active counts, last status, upcoming runs, Run All, and Pause/Resume. One application id, `com.sza.filler`, covers the Android app and the Wear OS app.

It is the local-storage Filler of FastMediaSorter as its own app, and an independent product: it shares no application
code with the other products of the family, only the published contracts.

On a phone, tap Use app folder to switch back to Filler's own folder.

## Building

With JDK and the Android SDK installed, `./gradlew :phone:assembleDebug :wear:assembleDebug` builds the debug APKs of
the phone app and the watch app. Where the product came from:
[docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md).

## Privacy

The developer receives none of your data: no account, no analytics, no advertising, no tracking. Filler has no
internet access, so nothing leaves the device; the phone app asks only for what runs a scheduled fill on time with the
app closed, and the watch app only for what keeps a fill going while its screen is dark. The full policy:
[privacy policy](https://serzhyale.github.io/Filler_Android/privacy.html).

## Installing the APK from GitHub Releases or SourceForge

The signed phone and watch APKs published outside Google Play make Android ask to allow unknown apps from one source and
may show a Play Protect notice about the developer. What each prompt is, why it appears and exactly what to tap is in the
[install guide](docs/INSTALL_TRUST.md). The same app on Google Play is signed by Play App Signing and meets none of these
prompts.

To track signed GitHub Release phone APKs automatically with [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D), add `https://github.com/SerZhyAle/Filler_Android` with the APK filter `^filler-phone-.*\.apk$` (or `^filler-wear-.*\.apk$` on Wear OS). See the [install guide](docs/INSTALL_TRUST.md) for Android's unknown-apps and Play Protect prompts.

## Contact

Email [sza@ukr.net](mailto:sza@ukr.net), GitHub [SerZhyAle](https://github.com/SerZhyAle). Questions and bug reports are
welcome as [GitHub issues](https://github.com/SerZhyAle/Filler_Android/issues).

This project is developed with heavy AI assistance; the author reviews every change.

## License

MIT - see [LICENSE](LICENSE).

# Play listing - English

The text of the three store fields of `com.sza.filler` on Google Play. The Russian text is
[PLAY_LISTING-ru.md](PLAY_LISTING-ru.md) and the Ukrainian [PLAY_LISTING-uk.md](PLAY_LISTING-uk.md); the headings are the
console's field names in all three. Limits: title 30 characters, short description 80, full description 4000. Store
name "Filler: Fill Storage Space", category Tools, contact `sza@ukr.net`: owner decisions of 2026-11-13 (S0007). The title
and the short description carry no "free": the console flagged "Free Space" in both as a keyword that indicates price
(owner's rename of the same day, from "Filler: Fill Free Space"). The text
is built around the single purpose and differs from FastMediaSorter's listing (S0016 question 1, answer A). It does not
claim what the upstream spec rules out (FastMediaSorter S4521 non-goals): no capacity verification, no data recovery,
no guaranteed secure erasure, no network or cloud storage. Written as a shipped, present-tense fact (canon invariant
17); the text goes public only with the first published release.

## Title

Filler: Fill Storage Space

## Short description

Fill a storage's empty space with temporary files, then delete them again

## Full description

Filler fills the free space of a storage device with temporary files and then deletes them again. Your own files stay as they are.

Choose where
Pick built-in storage or a memory card, or a folder on it, in the Android folder picker, or start at once in Filler's own folder. Filler shows the free space it measured and the part it keeps free for the system. By default it keeps 1 GB free; before a run you can lower this to as little as 10 MB.

On a phone, tap Use app folder to switch back to Filler's own folder.

Fill and follow it
One confirmation names the folder, the amount and the part kept free before anything is written. During the run you see how much is written, the percentage and the time left. You can stop at any moment, and the files written so far are deleted.

Clean up, always
Filler deletes only the files it wrote itself, never anything else. It keeps a list of them, so after a stop, a write error, a restart or a removed memory card it offers to delete what is left as soon as the storage is back.

On a schedule
Save a schedule and Filler fills a folder at the set start time and interval with the app closed, even after the phone restarts, then deletes the files. Each schedule keeps your chosen reserve free (1 GB by default), and every run is listed with its time and result. A resizable home-screen widget shows active schedules, last status, and upcoming runs with Run All and Pause/Resume controls.

Any device, and the watch
Filler works with touch, keyboard, mouse and D-pad, in portrait and landscape, on phones, tablets and other Android devices, and on Wear OS watches.

On Wear OS watches, the Filler tile shows free storage, the reserve target, and current run or cleanup status, and opens Filler in one tap.

A Wear OS watch face complication shows free watch storage (short text or ranged arc) and opens Filler on tap.

Privacy
Filler has no internet access: no account, no analytics, no advertising, no tracking. Nothing leaves your device.

The Android app's interface is in 13 languages.

## What's new

Runs on Android 7.0 and newer. Clearer main screen, fill options, schedules and widget. An interrupted fill is shown at the top with its size; clearing the run history asks first. A resumed fill keeps your amount limit and reserve. Cleanup finishes even when the chosen folder was deleted. Better layouts with large fonts and right-to-left languages. Watch: clearer screen and tile, recovery of an interrupted fill, stronger contrast in light themes.

## Console fields (2026-11-13)

The listing sources of the other product languages are the `PLAY_LISTING-<code>.md` files beside this one (ru and uk
hand-written, the rest rendered by `tools/locale/render-translations.ps1`, `FILLER-0079`, 2026-11-27). The console
holds en-US, ru-RU and uk only; entering the ten further listing languages (the `play` codes of
`tools/locale/locales.json`) is a console step of FILLER-0022.

Entered in the Play Console for `com.sza.filler` (app 4975443931674740940) from this file and its two translations: App
name, short and full description in en-US (default), ru-RU and uk, re-entered the same day after the rename and the
reserve sentence of S0005 (the counters read 26, 73, 1348 / 26, 74, 1438 / 26, 73, 1405; on 2026-11-14, S0039, the interface-language line of the three
descriptions became the 13 languages of the Android app, so the console holds the earlier three-language line and these counters
until the descriptions are re-entered and the counters compared, S0022). Store settings: category Tools, contact email `sza@ukr.net`, website empty until a landing at
`https://serzhyale.github.io/Filler_Android/` answers 200, then the landing, never the repository. Graphics:
`icon-512.png` and `feature-graphic-1024x500.png` beside this file, render targets of
`tools/store/render-store-assets.ps1`; ru-RU and uk fall back to them. The screenshot sets are in
`screenshots/phone/<locale>/` (four of 1080 x 1920: main, filling, schedule, settings) and `screenshots/wear/<locale>/`
(three of 454 x 454: main, confirm, filling) for en-US, ru-RU and uk, 24-bit PNG, taken on emulators on 2026-12-03
from the release build 2.61.2032.158 (FILLER-0095; the shots its last fix did not touch carried over from
2.61.2032.123, which differs only in the watch run view's opening position). They replace the 2026-11-27 sets of the
debug build 2.61.1271.934 (S0022; the owner's choice of 2026-11-20), whose fourth phone shot showed the help overlay
removed by FILLER-0087. They are listing graphics and prove no device check. Form factors: Wear
OS added (its three steps - Wear screenshots, a Wear bundle on a testing track, the review-policy opt-in - wait for the
release); Android XR stays Active by Google's default. The App content answers are in
[PLAY_DATA_SAFETY.md](PLAY_DATA_SAFETY.md), "Console record". The "On a schedule" paragraph of the full description
(S0025, 2026-11-14) is in these files and not in the console; it is entered with the other console steps of S0022.

Re-entered 2026-11-17 (S0022, browser session): the full description of en-US, ru-RU and uk replaced from these three
files; the App name and the short description already equalled them byte for byte (SHA-256 of the field value against
the trimmed section body). Read back after a page reload, the console counters are 26 / 73 / 1574 (en-US),
26 / 74 / 1703 (ru-RU) and 26 / 73 / 1665 (uk), equal to the files, and each field's SHA-256 equals its section's. Saved
as a draft only. The listing's Review step was then answered with the AI asset declaration "Label assets as created or
edited using AI" for the icon and the feature graphic (the owner's answer of 2026-11-17), but its Save was refused with
"Upload at least 2 phone/tablet or wear screenshots": the listing stays "Draft" until the screenshot sets above are
uploaded, and the Dashboard task "Set up your store listing" stays open. Website still empty: the landing answered
404 on 2026-11-17.

Updated 2026-12-10 (`FILLER-0104`): after the 2026-12-09 `ZLFS` rejection of `261203219` (Play listing description did
not mention the Wear OS tile feature), added the Wear OS tile paragraph to `Full description` in all 13 `PLAY_LISTING*.md`
files. Re-entered in Console and sent for review 2026-12-11 (`FILLER-0104`): the 13 full descriptions of release
`2.61.2032.158` plus the tile paragraph. The "Use app folder" sentence of these files is not in the console: it enters
with the release that ships the button.

Updated 2026-12-16 (`FILLER-0133`): added the Wear OS watch face complication paragraph (`FillerComplicationService`,
`FILLER-0117`) to `Full description` in all 13 `PLAY_LISTING*.md` files. At the next Google Play submission, update the
live listings and verify the description by reading it back through the Play API (`edits.listings`), not only from the
repository files.

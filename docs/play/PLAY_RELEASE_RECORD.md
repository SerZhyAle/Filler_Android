# Google Play release record

One console app, `com.sza.filler`, receives the phone and Wear OS bundles. This is the release record for
`GOOGLE-PLAY` 0.7 sections 4, 8E, 9, 10 and 11. Store evidence references here and keep credentials outside the repository.
FILLER-0022 carries first-publication evidence. Follow the [release procedure](../../tools/release/README.md)
for Play API uploads and separately authorized Console actions.

## Signing and distribution

| Item | Decision or observation | Evidence still needed |
| --- | --- | --- |
| App signing | Product-owned app signing key, Play App Signing (owner, 2026-11-13) | Created 2026-11-17: `P:\ANDROID\Filler_credentials\filler-app-signing.jks`, alias `filler`, local SHA-256 `DE:D8:51:52:C6:31:42:6D:EF:2C:A1:D6:FB:FB:F9:B2:1F:55:85:A5:3E:62:88:5B:A0:FF:1B:84:56:FF:98:1D`. Imported 2026-11-17 (Change key, see below); console SHA-256 equal, character for character. |
| Upload signing | Separate product-owned upload key for both bundles | Created 2026-11-17: `filler-upload.jks`, alias `filler-upload`, local SHA-256 `25:16:C8:BE:E1:08:59:DA:C4:54:73:E2:FA:02:2C:99:C0:8B:7E:87:A1:6F:1F:3E:DE:80:99:25:C7:0C:97:53`, certificate `upload_certificate.pem` beside it. Registered 2026-11-17 in the same save as the app signing key; console SHA-256 equal, character for character. |
| Countries | All countries and regions available, including rest of world, never narrowed (S0022) | Selected 2026-11-27 (`FILLER-0056`): all `178` available countries and regions including Rest of World on `production` (synced to `wear:production`). Compare every later release against `178` + Rest of World so reach is never narrowed. |
| First internal testing link | One first publication per form factor goes through internal testing | Recorded 2026-11-27 (`Active`, `License testers (auto-generated)` attached): phone `https://play.google.com/apps/internaltest/4701706495136225469` (`261127225`), Wear OS `https://play.google.com/apps/internaltest/4699773288954818807` (`261127229`). |

Before the first upload, use `pepk` on OpenJDK or with signed BouncyCastle first on the classpath, as the contract's
rule 4 describes; the OpenJDK-only route is unverified in that contract, so verify the actual export exit code. Keep
passwords inside the owner's local process and never print them. After saving both keys in the
same preferences change, compare the app signing and upload fingerprints with their respective local certificates.
The fingerprints and the owner's sign-off are release evidence, not values inferred from a draft app.

### Key exchange in the console (2026-11-17, browser session on the owner's order)

- Before: App integrity has moved to Protected with Play > Play Store protection > Manage Play app signing. The app held
  a Google-generated app signing key, "In use", install base 0.0%, SHA-256
  `3B:B2:AB:27:9E:D1:82:A8:DD:BD:FE:B3:49:99:5C:62:41:5F:99:89:BF:4E:99:9B:A2:B8:A6:FD:1C:34:31:29`, with one row under
  "Previous app signing keys" (first used 13 Nov 2026, 16:55, 0%, "Quantum-ready (beta)"). Test and release showed every
  track empty ("Get started"), so nothing had been uploaded.
- Choice: Change key > "Export and upload a key from Java keystore" (the dialog also offers "Let Google manage" and "Use
  the same key as another app in this developer account"). The console's encryption public key for this app has SHA-256
  `4A9415A138B50DD2F35D8E19965A50F2283D086302D50CA60E3241420AAA23B3`, not the `0935D8..` key of the DeviceInfo exchange:
  the key is per app, so the zip was regenerated with it (`pepk` with signed BouncyCastle 1.79 first on the classpath,
  Oracle JDK 21, exit 0, 4394 bytes). The zip and `upload_certificate.pem` were attached in the same dialog and saved
  together (`GOOGLE-PLAY` rules 2-4). The `.pem` was attached by the owner: the browser tool refuses a `.pem` on the
  agent's word, as rule 3 records.
- After: the page shows the app signing key and a separate Upload key. Read back from the console's copy buttons:

| Key | Expected (local keystore) | Console | Equal |
| --- | --- | --- | --- |
| App signing | `DE:D8:51:52:C6:31:42:6D:EF:2C:A1:D6:FB:FB:F9:B2:1F:55:85:A5:3E:62:88:5B:A0:FF:1B:84:56:FF:98:1D` | `DE:D8:51:52:C6:31:42:6D:EF:2C:A1:D6:FB:FB:F9:B2:1F:55:85:A5:3E:62:88:5B:A0:FF:1B:84:56:FF:98:1D` | yes |
| Upload | `25:16:C8:BE:E1:08:59:DA:C4:54:73:E2:FA:02:2C:99:C0:8B:7E:87:A1:6F:1F:3E:DE:80:99:25:C7:0C:97:53` | `25:16:C8:BE:E1:08:59:DA:C4:54:73:E2:FA:02:2C:99:C0:8B:7E:87:A1:6F:1F:3E:DE:80:99:25:C7:0C:97:53` | yes |

## Bundles and used version codes

The 2026-11-17 and 2026-11-20 Console observations showed empty tracks and no `Foreground service permissions` row.
On `2026-11-27` (`FILLER-0056`), the owner-authorized first release uploaded and committed phone `261127225` and Wear
OS `261127229` (`2.61.1272.253`) through Play API edit `16821956092468387989` (`mode=automatic`, `held=0`), promoted
both to `internal` and `wear:internal` (`PUBLISHED`), saved the `dataSync` declaration in App content, submitted both
on `production` and `wear:production` (`IN_REVIEW`), and archived both signed AABs below. After Google rejected that
batch on `2026-12-03` (`ZLFS`, the watch splash icon), `FILLER-0095` committed phone `261203215` and Wear OS
`261203219` (`2.61.2032.158`) on all four tracks through Play API edit `14388417497656694079` (`mode=held`,
`held=1`), replacing `2.61.1272.253` on each, and resubmitted the batch in Console. Before every upload, read
the full history for both families, including cancelled
releases, and compare the current candidate with the previous artifact. Preserve each AAB that
reached a track in durable owner-controlled storage under a name containing its versionCode, with its SHA-256 and
the associated release evidence; do not rely on the disposable preflight folder. Preserve its embedded R8 mapping
and native symbols, if present. A bundle is never treated as absent merely because a track was cancelled.

| Date observed | Family | versionCode | Track and status | Bundle archive and SHA-256 |
| --- | --- | --- | --- | --- |
| 2026-11-27 | phone | `261127225` (`2.61.1272.253`) | `internal`: `PUBLISHED` / `completed` (`Active`, `License testers (auto-generated)` attached, join link `https://play.google.com/apps/internaltest/4701706495136225469`); `production`: `IN_REVIEW` / `completed` (178 countries/regions including Rest of World, 100% full rollout staged and sent in the 25-change review batch) | `P:\ANDROID\Filler_credentials\releases\filler-phone-2.61.1272.253-261127225.aab`, SHA-256 `75d87238545c192c1ce81874a74871bf9716da76f6e345afcc453dce43c23910` |
| 2026-11-27 | wear | `261127229` (`2.61.1272.253`) | `wear:internal`: `PUBLISHED` / `completed` (`Active`, `License testers (auto-generated)` attached, join link `https://play.google.com/apps/internaltest/4699773288954818807`); `wear:production`: `IN_REVIEW` / `completed` (178 countries/regions synced with phone Production, Wear OS opt-in accepted, W9 192 dp + 227 dp store-build walks passed, 100% full rollout sent in the 25-change review batch) | `P:\ANDROID\Filler_credentials\releases\filler-wear-2.61.1272.253-261127229.aab`, SHA-256 `a066bada785910520004d0e422302e0940256b51464f6009efc756ae289d586a` |
| 2026-12-03 | phone | `261203215` (`2.61.2032.158`) | `internal`: `PUBLISHED` / `completed`; `production`: `IN_REVIEW` / `completed` (100% full rollout, the 177 countries plus Rest of World kept, sent in the 25-change resubmission batch); replaced `261127225` on both tracks | `P:\ANDROID\Filler_credentials\releases\filler-phone-2.61.2032.158-261203215.aab`, SHA-256 `8cce8ba9c1449b341f410f39eb6bc5bce8e2403f0cd674b58b624ac3e39a0094` |
| 2026-12-03 | wear | `261203219` (`2.61.2032.158`) | `wear:internal`: `PUBLISHED` / `completed`; `wear:production`: `IN_REVIEW` / `completed` (100% full rollout, sent in the 25-change resubmission batch); replaced the rejected `261127229` on both tracks (Policy status "How to fix" of issue `4985982475820829944`) | `P:\ANDROID\Filler_credentials\releases\filler-wear-2.61.2032.158-261203219.aab`, SHA-256 `efa5abd54d8a6ad563ad0031e90bfd41ea98c51fd596ff8e714bc7f72575e563` |

### First-use and access evidence

| Prerequisite | Recorded observation | Evidence required to proceed |
| --- | --- | --- |
| Accepted prior artifact for `com.sza.filler` | Satisfied on `2026-11-27` (`FILLER-0056`): owner authorized the exact release (`Owner go` recorded in `FILLER-0056`); phone `261127225` and wear `261127229` uploaded and committed via Play API edit `16821956092468387989` (`mode=automatic`, `held=0`), promoted to `internal` + `wear:internal` (`PUBLISHED`), then promoted to `production` + `wear:production` (`IN_REVIEW`) in Play Console (`release-ledger probe` read-back). | Retain both durable `.aab` archives and pass them as `previous` in `play-input.json` on every later release. |
| Saved App content declaration covering both `dataSync` uses | Completed on `2026-11-27`: selected `Local processing -> Other` in `app-content/foreground-services`, supplied emulator demonstration clip (`Filler - dataSync foreground service demo.mp4`, `45.3s`, `720x1280`, showing phone `ScheduledFillWorker` ongoing notification and Wear OS `FillerRunService` ongoing notification + stop/cleanup) shared publicly on Google Drive (`https://drive.google.com/file/d/19Zz3iUMuKYdQbRl1KzWvs0fECoRbKBq9/view?usp=drivesdk`), saved, and read back `Need attention: 0` (`You're all caught up`) in `app-content/overview`. Re-running `check-play-preupload.ps1` passed cleanly. | Track Google review outcome (`FILLER-0022`); declare and save any future new FGS type before API upload. |
| Filler API permissions and track IDs | Verified write access on `2026-11-27` for `fastmediasorter-publisher@fastmediasorter.iam.gserviceaccount.com` (`C:\Users\serzh\.sza\secrets\play-publisher.json`): committed edit `16821956092468387989` (13 listing languages, store icon 512x512, feature graphic 1024x500, 12 phone + 9 wear screenshots, `internal` @ `261127225` + `wear:internal` @ `261127229` draft, `held=0`), receipt SHA-256 `66c5b62521e17a96445bbeb5b615a9728a5b71aec8199c1f0f4330f2b1fa7100` under `SZA\play-publishing`. (`play-release-ledger-reader.json` is read-only and answered HTTP 403 at `validate`.) | Confirmed for API tracks (`internal`, `wear:internal`, `production`, `wear:production`) and 13-language listing; `Store settings` website URL (holder `H03` in `docs/site-held-addresses.jsonl`) saved in Console on `2026-11-27`. |

The first two rows stop API writes under `GOOGLE-PLAY` 0.7 section 8C whenever prior-artifact history or a required
new foreground-service declaration is missing. On `2026-11-22` (`FILLER-0063`) the owner kept the API-only upload
order; on `2026-11-27` (`FILLER-0056`) the owner authorized the `2.61.1272.253` release, Play accepted the first-AAB
API upload and guarded automatic draft commit (`edit 16821956092468387989`), and Play Console surfaced and saved the
`dataSync` declaration once `internal` and `wear:internal` went active. Subsequent releases compare the merged
candidate manifests against the retained `261127225` and `261127229` AABs and stop under section 8C if an undeclared
new foreground-service permission or type appears.

## Review batches and verdicts

Phone and Wear OS changes included in the same release share one edit and one intended review submission (**Shape 1 - One salvo** under `GOOGLE-PLAY` 0.6 section 10 rule 31: phone and Wear OS tracks, release notes and changed listing in one edit when watch changed; unchanged watch omitted per rule 6). The machine-wide per-package lock `%LOCALAPPDATA%\sza\play-publishing\<package>.lock` (`GOOGLE-PLAY` 0.5 section 9) is held by the external FMS Python publisher and the canon `release-ledger probe`; this repository has no local script that calls `edits.insert`. Live track and release-notes reads follow `GOOGLE-PLAY` 0.7 section 11.
Record each submission below, including its id, change count and date. Serialize deliberately separate batches
and wait for the app-wide review verdict before the next commit. The first bundle of each form factor goes to
its internal-testing track before production, subject to the first-use requirements above.
Screenshots, the watch testing bundle, and the Wear OS opt-in follow the order of `GOOGLE-PLAY` rule 12.

| Submitted date | Submission ID | Change count | Changes and versionCodes | Commit mode and evidence | Verdict reference |
| --- | --- | --- | --- | --- | --- |
| 2026-11-27 | Console `Publishing overview` batch (`Changes in review`) | 25 | `production` (`261127225`, `2.61.1272.253`, 178 countries incl. Rest of World, 100% rollout), `wear:production` (`261127229`, `2.61.1272.253`, Wear OS opted-in, 100% rollout), 13 store listings + media + Website (`H03`), App content (`Content Rating`, `Target audience 18+`, `Privacy policy`, `Ads`, `Data safety`, `Health apps`, plus `What you've told us` incl. `Foreground services` with Drive video `19Zz3iUMuKYdQbRl1KzWvs0fECoRbKBq9`), `Store settings` (`Tools`) | Play API edit `16821956092468387989` (`held=0`) + Console single-salvo submit (`Send 25 changes for review`); `release-ledger probe` reads `IN_REVIEW` / `completed` on `production` (`261127225`) and `wear:production` (`261127229`) | `Rejected` 2026-12-03 (routing ID `ZLFS`, verdict table below) |
| 2026-12-03 | Console `Publishing overview` batch (`Changes in review`) | 25 | The same 25 changes with `production` (`261203215`, `2.61.2032.158`, 100% rollout) and `wear:production` (`261203219`, `2.61.2032.158`, 100% rollout) in place of `2.61.1272.253`; 13 store listings with the new "What's new", the schedule and widget paragraph and 21 new screenshots | Play API edit `14388417497656694079` (`automatic` refused by managed publishing, `held=1`) + Console single-salvo submit (`Send changes for review`, "Running quick checks" first); `release-ledger probe` reads `IN_REVIEW` / `completed` on `production` (`261203215`) and `wear:production` (`261203219`), `PUBLISHED` on `internal` and `wear:internal` | pending |

For every verdict, add a row with the date, routing id, all versionCodes named, each claim separately and its own
carrier ticket. Do not attribute a watch-only claim to the phone. An approved batch is proven public only after the
public page has been read, including its update date, version, description and served image evidence.

| Verdict date | Routing id | Named versionCodes | Claim | Carrier ticket | Public-page evidence |
| --- | --- | --- | --- | --- | --- |
| 2026-12-03 | `ZLFS` | `261127229` (`wear:production`) | `Rejected` (App Status in the Google Play Support email): Wear App Quality Guidelines - Missing app icon in splash screen (no 48x48dp app icon on a black background during startup, "Branded launch"); the email names no other issue and no phone versionCode | `FILLER-0094` | none: not published |

## Per-release evidence

`tools/release/README.md` gives the pre-upload input and read-back commands. Keep their commands, exit codes,
output, manual observations and the final receipt with the release. Record the exact authorization, approved
batch, edit ownership, app-wide review check before each commit request, review guard, mode and result. Retain
the qualifying refusal for a held commit and the independent reconciliation of any indeterminate result.
After commit, record the track codes, rollout and notes, then any track lifecycle summary with its date. Keep
the Console review batch, policy claims and public-page observation as separate evidence.

Read the current target API floors, check stale artifacts on every track, and confirm the App content answers
against the store build. For the watch, the owner proves the release build on the 192 dp and 227 dp round shapes,
including mid-gesture, before review
(S0020). A Play warning is not counted as cleared until the contract's required uploads show it gone.

### Release `2.61.1272.253` (`2026-11-27`, `FILLER-0056`)

- **Authorization and build verdict:** owner `Owner go` recorded in `FILLER-0056` for `internal@261127225`, `wear:internal@261127229` and `listing`. Commit `bcc682cf08e349e3623194ae11feb4512dc93de0` (`v2.61.1272.253`) passed `preflight.ps1` (`verdict=PASS`, `shippable=false` because `play-upload` was `OPEN` before `-PlayState` and `-Bundletool` were passed while the Console `Foreground service permissions` form did not yet exist). After `internal` and `wear:internal` went active and the `dataSync` declaration was saved (`Need attention: 0`), `check-play-preupload.ps1` passed standalone (`bundletool-all-1.18.3.jar`, target-API floors `phone=36` and `wear=35`, `problems=[]`), `update-proof.ps1` passed on phone and Wear OS emulators (`2.61.1272.100 -> 2.61.1272.253`), and W9 `192 dp` and `227 dp` round store-build walks passed (`FILLER-0020`).
- **Guarded API commit and track read-backs:** `fastmediasorter-publisher@fastmediasorter.iam.gserviceaccount.com` committed Play API edit `16821956092468387989` under `%LOCALAPPDATA%\sza\play-publishing\<package>.lock` (`changesInReviewBehavior=ERROR_IF_IN_REVIEW`, `mode=automatic`, `held=0`, `committedAt=2026-11-27T22:17:21+00:00`, receipt SHA-256 `66c5b62521e17a96445bbeb5b615a9728a5b71aec8199c1f0f4330f2b1fa7100`, 13 release-notes languages and 13 store listings). `release-ledger probe` read back `internal` (`261127225`) and `wear:internal` (`261127229`) `PUBLISHED` / `completed`, and after the Console 25-change review submission read back `production` (`261127225`) and `wear:production` (`261127229`) `IN_REVIEW` / `completed` (`docs/releases/history.jsonl`).
- **Open items:** the 25-change batch was rejected on 2026-12-03 for the Wear OS splash icon (`261127229`, verdict table above); the fixed Wear OS bundle (`FILLER-0094`) went to review with release `2.61.2032.158` below. Public store-page serving (`https://play.google.com/store/apps/details?id=com.sza.filler&hl=en_US` answers `404` while `IN_REVIEW`, proven after approval with `record-play-public.ps1`), and physical-device checks (`FILLER-0006`, `FILLER-0020`) remain tracked in `FILLER-0022`. A single-invocation `preflight.ps1 -PlayState <same-day-state> -Bundletool <jar>` producing `shippable=true` against the retained `261127225` and `261127229` `previous` bundles and `read-play-tracks.ps1` run at the next authorized release.

### Release `2.61.2032.158` (`2026-12-03`, `FILLER-0095`)

- **Authorization and build verdict:** the owner's order of 2026-12-03 for release package 2 and the Play resubmission, with the `Owner go` line for `internal@261203215 production@261203215 wear:internal@261203219 wear:production@261203219 listing` in `FILLER-0095`. Commit `23aa5ae66ecc0f951c038a23318822b8836fe5cd` (`v2.61.2032.158`) passed `preflight.ps1 -PlayState -Bundletool` in one invocation (`verdict=PASS`, `shippable=true`, `play-upload` exit 0 against the retained `261127225` and `261127229` bundles, target-API floors `phone=36` and `wear=35`, foreground `dataSync` unchanged; the watch ABI list `arm64-v8a, armeabi-v7a, x86, x86_64` accepted by the owner on 2026-12-03 in `play-input.json` `acceptedReach`). `update-proof.ps1` passed on phone and Wear OS emulators (`2.61.1272.253 -> 2.61.2032.158`); the release watch APK shows the launcher icon on black at startup on API 28 and API 37 (`FILLER-0094` gate); W9 `192 dp` and `227 dp` round store-build walks passed after the run view's opening position was fixed (`23aa5ae`; the walk of the earlier candidate `2.61.2032.123` failed at `192 dp`, which was never tagged or uploaded).
- **Guarded API commit and track read-backs:** `fastmediasorter-publisher@fastmediasorter.iam.gserviceaccount.com` built Play API edit `14388417497656694079` (both AABs uploaded once and attached to the second track, 13 release-notes languages, 13 listings with 21 new screenshots in en-US, ru-RU and uk). `edits.validate` and the automatic commit were refused because managed publishing is on; after a fresh Publishing overview check the held commit succeeded (`changesInReviewBehavior=ERROR_IF_IN_REVIEW`, `changesNotSentForReview=true`, `held=1`, receipt `com.sza.filler.8594156f8fab91104572d4c2f133653b4786b90e00c7a75161f7142fd149c74a.committed.json`, SHA-256 `265ecebd5eea665df396406282de33b48dfa29e5c637f5eb79d994024f3048c5`). Publishing overview then listed the 25 changes with `2.61.2032.158` on Production and Production (Wear OS); `Send changes for review` moved them to `Changes in review` (Play's quick checks first). `release-ledger probe` read back `internal` (`261203215`) and `wear:internal` (`261203219`) `PUBLISHED` / `completed`, `production` (`261203215`) and `wear:production` (`261203219`) `IN_REVIEW` / `completed` (`docs/releases/history.jsonl`).
- **Open items:** Google's verdict on the batch; with managed publishing on, an approved batch waits under `Changes ready to publish` until someone presses Publish in Publishing overview, and only then is the public page checked with `record-play-public.ps1`. Physical-device checks (`FILLER-0006`, `FILLER-0020`) stay open in `FILLER-0022`.
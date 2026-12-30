# Filler für Android

<!-- languages -->
Sprachen: [English](README.md) - [Русский](README_ru.md) - [Українська](README_uk.md) - Deutsch - [Italiano](README_it.md) - [Español](README_es.md) - [Français](README_fr.md) - [Português](README_pt.md) - [العربية](README_ar.md) - [हिन्दी](README_hi.md) - [বাংলা](README_bn.md) - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

Filler füllt den freien Speicherplatz eines Speichergeräts mit temporären Dateien und löscht sie anschließend wieder. Sie wählen den internen Speicher, eine Speicherkarte oder einen Ordner darauf; Filler zeigt den gemessenen freien Speicher und den für das System freigehaltenen Teil an, schreibt bis zur bestätigten Menge samt geschriebener Größe, Prozentwert und verbleibender Zeit im Blick und löscht jede geschriebene Datei wieder - nach dem Abschluss, einem Stopp, einem Schreibfehler, einem Neustart oder einer entfernten Speicherkarte. Ihre eigenen Dateien bleiben unverändert. Auf dem Telefon läuft eine Füllung auch nach Zeitplan: zur festgelegten Startzeit und im eingestellten Intervall bei geschlossener App, sogar nach einem Neustart, wobei die gewählte Reserve frei bleibt (standardmäßig 1 GB) und jeder Lauf im Verlauf erscheint, ergänzt durch ein größenveränderliches Startbildschirm-Widget für aktive Anzahl, letzten Status, anstehende Läufe, Alle ausführen und Pausieren/Fortsetzen. Eine Anwendungs-ID, `com.sza.filler`, deckt die Android-App und die Wear-OS-App ab.

Es ist der Filler für lokalen Speicher aus FastMediaSorter als eigene App und ein unabhängiges Produkt: Es teilt keinen Anwendungscode mit den anderen Produkten der Familie, nur die veröffentlichten Verträge.

Tippen Sie auf dem Smartphone auf „App-Ordner verwenden“, um zum eigenen Ordner von Filler zurückzukehren.

## Bauen

Wenn JDK und das Android SDK installiert sind, baut `./gradlew :phone:assembleDebug :wear:assembleDebug` die Debug-APKs der Telefon-App und der Uhr-App. Woher das Produkt stammt: [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md).

## Datenschutz

Der Entwickler erhält keine Ihrer Daten: kein Konto, keine Analyse, keine Werbung, kein Tracking. Filler hat keinen Internetzugriff, daher verlässt nichts das Gerät; die Telefon-App fordert nur an, was ein geplantes Füllen bei geschlossener App pünktlich laufen lässt, und die Uhr-App nur, was ein Füllen bei dunklem Bildschirm weiterlaufen lässt. Die vollständige Erklärung: [Datenschutzerklärung](https://serzhyale.github.io/Filler_Android/privacy-de.html).

## APK aus GitHub Releases oder SourceForge installieren

Die außerhalb von Google Play veröffentlichten signierten APKs für Telefon und Uhr bringen Android dazu, nach der Erlaubnis für unbekannte Apps aus einer Quelle zu fragen, und können einen Play Protect-Hinweis zum Entwickler anzeigen. Was jeder Hinweis ist, warum er erscheint und worauf genau Sie tippen, steht in der [Installationsanleitung](docs/INSTALL_TRUST-de.md). Dieselbe App bei Google Play ist durch Play App Signing signiert und löst keinen dieser Hinweise aus.

Um signierte Telefon-APKs aus GitHub Releases automatisch mit [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D) zu verfolgen, fügen Sie `https://github.com/SerZhyAle/Filler_Android` mit dem APK-Filter `^filler-phone-.*\.apk$` hinzu (oder `^filler-wear-.*\.apk$` unter Wear OS). Hinweise zu den Android-Abfragen zu unbekannten Apps und Play Protect stehen in der [Installationsanleitung](docs/INSTALL_TRUST-de.md).

## Kontakt

E-Mail [sza@ukr.net](mailto:sza@ukr.net), GitHub [SerZhyAle](https://github.com/SerZhyAle). Fragen und Fehlerberichte sind als [GitHub-Issues](https://github.com/SerZhyAle/Filler_Android/issues) willkommen.

Dieses Projekt wird mit umfangreicher KI-Unterstützung entwickelt; der Autor prüft jede Änderung.

## Lizenz

MIT - siehe [LICENSE](LICENSE).

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/de.json. Never edit it by hand. -->

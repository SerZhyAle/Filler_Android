# Filler per Android

<!-- languages -->
Lingue: [English](README.md) - [Русский](README_ru.md) - [Українська](README_uk.md) - [Deutsch](README_de.md) - Italiano - [Español](README_es.md) - [Français](README_fr.md) - [Português](README_pt.md) - [العربية](README_ar.md) - [हिन्दी](README_hi.md) - [বাংলা](README_bn.md) - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

Filler riempie lo spazio libero di un dispositivo di archiviazione con file temporanei e poi li elimina di nuovo. Scegli la memoria interna, una scheda di memoria o una cartella; Filler mostra lo spazio libero misurato e la parte lasciata libera per il sistema, scrive fino alla quantità confermata con avanzamento, percentuale e tempo rimanente in vista ed elimina ogni file scritto - al termine, dopo un arresto, un errore di scrittura, un riavvio o la rimozione della scheda. I tuoi file restano intatti. Sul telefono il riempimento funziona anche su pianificazione: all'ora di avvio e all'intervallo impostati ad app chiusa, anche dopo un riavvio, mantenendo libera la riserva scelta (1 GB per impostazione predefinita) ed elencando ogni esecuzione nella cronologia, con un widget ridimensionabile nella schermata iniziale per conteggio attivo, ultimo stato, prossime esecuzioni, Esegui tutto e Metti in pausa/Riprendi. Un solo identificativo applicazione, `com.sza.filler`, copre l'app Android e l'app Wear OS.

È il Filler per la memoria locale di FastMediaSorter come app a sé, ed è un prodotto indipendente: non condivide codice applicativo con gli altri prodotti della famiglia, solo i contratti pubblicati.

Sul telefono, tocca Usa cartella dell’app per tornare alla cartella di Filler.

## Compilazione

Con il JDK e l'Android SDK installati, `./gradlew :phone:assembleDebug :wear:assembleDebug` compila gli APK di debug dell'app per telefono e dell'app per orologio. Da dove viene il prodotto: [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md).

## Privacy

Lo sviluppatore non riceve alcun tuo dato: nessun account, nessuna analisi, nessuna pubblicità, nessun tracciamento. Filler non ha accesso a Internet, quindi nulla lascia il dispositivo; l'app per telefono chiede solo ciò che permette a un riempimento pianificato di essere eseguito in orario con l'app chiusa, e l'app per orologio solo ciò che fa continuare un riempimento mentre lo schermo è spento. L'informativa completa: [informativa sulla privacy](https://serzhyale.github.io/Filler_Android/privacy-it.html).

## Installare l'APK da GitHub Releases o SourceForge

Gli APK firmati per telefono e orologio pubblicati al di fuori di Google Play fanno sì che Android chieda di consentire app sconosciute da una sola origine e possono mostrare un avviso di Play Protect sullo sviluppatore. Che cos'è ogni richiesta, perché compare e che cosa toccare esattamente è spiegato nella [guida all'installazione](docs/INSTALL_TRUST-it.md). La stessa app su Google Play è firmata tramite Play App Signing e non incontra nessuna di queste richieste.

Per seguire automaticamente gli APK firmati per telefono di GitHub Releases con [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D), aggiungi `https://github.com/SerZhyAle/Filler_Android` con il filtro APK `^filler-phone-.*\.apk$` (oppure `^filler-wear-.*\.apk$` su Wear OS). Consulta la [guida all'installazione](docs/INSTALL_TRUST-it.md) per le richieste di Android sulle app sconosciute e Play Protect.

## Contatti

E-mail [sza@ukr.net](mailto:sza@ukr.net), GitHub [SerZhyAle](https://github.com/SerZhyAle). Domande e segnalazioni di bug sono benvenute come [issue su GitHub](https://github.com/SerZhyAle/Filler_Android/issues).

Questo progetto è sviluppato con un ampio aiuto dell'IA; l'autore rivede ogni modifica.

## Licenza

MIT - vedi [LICENSE](LICENSE).

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/it.json. Never edit it by hand. -->

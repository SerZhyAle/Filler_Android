# Filler pour Android

<!-- languages -->
Langues : [English](README.md) - [Русский](README_ru.md) - [Українська](README_uk.md) - [Deutsch](README_de.md) - [Italiano](README_it.md) - [Español](README_es.md) - Français - [Português](README_pt.md) - [العربية](README_ar.md) - [हिन्दी](README_hi.md) - [বাংলা](README_bn.md) - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

Filler remplit l'espace libre d'un support de stockage avec des fichiers temporaires puis les supprime. Vous choisissez le stockage interne, une carte mémoire ou un dossier ; Filler affiche l'espace libre mesuré et la part réservée au système, écrit jusqu'au volume confirmé avec la quantité écrite, le pourcentage et le temps restant visibles, et supprime chaque fichier créé - après la fin, un arrêt, une erreur d'écriture, un redémarrage ou le retrait de la carte. Vos propres fichiers restent intacts. Sur le téléphone, le remplissage fonctionne aussi selon une planification : à l'heure de début et à l'intervalle définis application fermée, même après redémarrage, en gardant libre la réserve choisie (1 GB par défaut) et en inscrivant chaque exécution dans l'historique, avec un widget redimensionnable sur l'écran d'accueil affichant les tâches actives, le dernier état, les prochaines exécutions, Tout exécuter et Mettre en pause/Reprendre. Un seul identifiant d'application, `com.sza.filler`, couvre l'application Android et l'application Wear OS.

C'est le Filler de stockage local de FastMediaSorter devenu une application à part entière, et un produit indépendant : il ne partage aucun code applicatif avec les autres produits de la famille, uniquement les contrats publiés.

Sur le téléphone, touchez Utiliser le dossier de l’application pour revenir au dossier de Filler.

## Compilation

Avec le JDK et le SDK Android installés, `./gradlew :phone:assembleDebug :wear:assembleDebug` compile les APK de débogage de l'application pour téléphone et de l'application pour montre. D'où vient le produit : [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md).

## Confidentialité

Le développeur ne reçoit aucune de vos données : pas de compte, pas d'analyse d'audience, pas de publicité, pas de pistage. Filler n'a aucun accès à internet, rien ne quitte donc l'appareil ; l'application pour téléphone ne demande que ce qui permet d'exécuter un remplissage planifié à l'heure, application fermée, et l'application pour montre que ce qui permet à un remplissage de continuer pendant que son écran est éteint. La politique complète : [politique de confidentialité](https://serzhyale.github.io/Filler_Android/privacy-fr.html).

## Installation de l'APK depuis GitHub Releases ou SourceForge

Les APK signés pour téléphone et montre publiés hors de Google Play amènent Android à demander d'autoriser les applications inconnues provenant d'une source, et peuvent afficher un avis de Play Protect au sujet du développeur. Le [guide d'installation](docs/INSTALL_TRUST-fr.md) explique ce qu'est chaque message, pourquoi il apparaît et exactement ce qu'il faut toucher. La même application sur Google Play est signée par Play App Signing et ne déclenche aucun de ces messages.

Pour suivre automatiquement les APK signés pour téléphone sur GitHub Releases avec [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D), ajoutez `https://github.com/SerZhyAle/Filler_Android` avec le filtre APK `^filler-phone-.*\.apk$` (ou `^filler-wear-.*\.apk$` sur Wear OS). Consultez le [guide d'installation](docs/INSTALL_TRUST-fr.md) pour les messages d'Android concernant les applications inconnues et Play Protect.

## Contact

E-mail [sza@ukr.net](mailto:sza@ukr.net), GitHub [SerZhyAle](https://github.com/SerZhyAle). Les questions et les signalements de bogues sont les bienvenus sous forme d'[issues GitHub](https://github.com/SerZhyAle/Filler_Android/issues).

Ce projet est développé avec une aide importante de l'IA ; l'auteur relit chaque modification.

## Licence

MIT - voir [LICENSE](LICENSE).

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/fr.json. Never edit it by hand. -->

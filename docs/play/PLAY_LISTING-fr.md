# Play listing - French (fr-FR)

The French text of the three store fields of `com.sza.filler`, rendered by
`tools/locale/render-translations.ps1` from [PLAY_LISTING.md](PLAY_LISTING.md) and
`tools/locale/dictionaries/fr.json`; never edit it by hand. The headings are the console's field names.

## Title

Filler: Fill Storage Space

## Short description

Remplit l'espace libre de fichiers temporaires, puis les supprime

## Full description

Filler remplit l'espace libre d'un périphérique de stockage avec des fichiers temporaires, puis les supprime. Vos propres fichiers restent intacts.

Choisissez l'emplacement
Choisissez le stockage interne ou une carte mémoire, ou un dossier de celle-ci, dans le sélecteur de dossiers d'Android, ou démarrez aussitôt dans le dossier propre à Filler. Filler affiche l'espace libre qu'il a mesuré et la part qu'il laisse libre pour le système. Par défaut, il laisse 1 Go libre ; avant une exécution, vous pouvez réduire cette part jusqu'à 10 Mo.

Sur le téléphone, touchez Utiliser le dossier de l’application pour revenir au dossier de Filler.

Remplir et suivre
Une seule confirmation indique le dossier, la quantité et la part laissée libre avant que quoi que ce soit ne soit écrit. Pendant l'exécution, vous voyez la quantité écrite, le pourcentage et le temps restant. Vous pouvez arrêter à tout moment, et les fichiers écrits jusque-là sont supprimés.

Nettoyage, toujours
Filler ne supprime que les fichiers qu'il a lui-même écrits, jamais rien d'autre. Il en tient une liste : après un arrêt, une erreur d'écriture, un redémarrage ou le retrait d'une carte mémoire, il propose donc de supprimer ce qui reste dès que le stockage est de retour.

Selon une planification
Enregistrez une planification et Filler remplit un dossier à l'heure de début et à l'intervalle choisis avec l'application fermée, même après un redémarrage du téléphone, puis supprime les fichiers. Chaque planification garde libre la réserve que vous choisissez (1 GB par défaut), et chaque exécution est consignée avec son heure et son résultat. Un widget redimensionnable de l'écran d'accueil affiche les planifications actives, le dernier état et les prochaines exécutions avec les commandes Tout exécuter et Mettre en pause/Reprendre.

Tout appareil, et la montre
Filler fonctionne au toucher, au clavier, à la souris et au D-pad, en portrait et en paysage, sur les téléphones, les tablettes et d'autres appareils Android, ainsi que sur les montres Wear OS.

Confidentialité
Filler n'a aucun accès à internet : pas de compte, pas d'analyse d'audience, pas de publicité, pas de pistage. Rien ne quitte votre appareil.

L'interface de l'application Android est disponible en 13 langues.

## What's new

Les planifications ont désormais heure de début, intervalle de répétition et réserve propre ; un widget redimensionnable les affiche avec « Tout exécuter » et « Tout mettre en pause ». Nouveaux Paramètres : langue, thème, « Garder l'écran allumé », journaux de diagnostic et À propos. L'aide s'ouvre hors ligne avec un récapitulatif des raccourcis clavier. L'app pour montre est refaite avec thèmes, paramètres et tuile Filler, ouvre Filler sur le téléphone et affiche son icône au démarrage.

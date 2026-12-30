# Filler para Android

<!-- languages -->
Idiomas: [English](README.md) - [Русский](README_ru.md) - [Українська](README_uk.md) - [Deutsch](README_de.md) - [Italiano](README_it.md) - Español - [Français](README_fr.md) - [Português](README_pt.md) - [العربية](README_ar.md) - [हिन्दी](README_hi.md) - [বাংলা](README_bn.md) - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

Filler llena el espacio libre de un almacenamiento con archivos temporales y luego vuelve a borrarlos. Eliges el almacenamiento interno, una tarjeta de memoria o una carpeta; Filler muestra el espacio libre medido y la parte que reserva para el sistema, escribe hasta la cantidad que confirmas con lo escrito, el porcentaje y el tiempo restante a la vista, y borra cada archivo que escribió - tras terminar, detenerse, producirse un error de escritura, reiniciar o retirar la tarjeta. Tus propios archivos quedan intactos. En el teléfono también funciona según una programación: a la hora de inicio y con el intervalo fijados con la aplicación cerrada, incluso tras reiniciar, manteniendo libre la reserva elegida (1 GB por defecto) y registrando cada ejecución en el historial, además de un widget redimensionable en la pantalla de inicio con el conteo activo, el último estado, las próximas ejecuciones, Ejecutar todo y Pausar/Reanudar. Un único identificador de aplicación, `com.sza.filler`, cubre la aplicación de Android y la de Wear OS.

Es el Filler de almacenamiento local de FastMediaSorter convertido en una app propia, y un producto independiente: no comparte código de aplicación con los demás productos de la familia, solo los contratos publicados.

En el teléfono, toca Usar carpeta de la app para volver a la carpeta de Filler.

## Compilación

Con el JDK y el Android SDK instalados, `./gradlew :phone:assembleDebug :wear:assembleDebug` compila los APK de depuración de la app para teléfono y de la app para reloj. De dónde viene el producto: [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md).

## Privacidad

El desarrollador no recibe ninguno de tus datos: sin cuenta, sin analíticas, sin publicidad, sin rastreo. Filler no tiene acceso a internet, así que nada sale del dispositivo; la app para teléfono pide solo lo que permite ejecutar un relleno programado a tiempo con la app cerrada, y la app para reloj solo lo que mantiene un relleno en marcha mientras su pantalla está apagada. La política completa: [política de privacidad](https://serzhyale.github.io/Filler_Android/privacy-es.html).

## Instalación del APK desde GitHub Releases o SourceForge

Los APK firmados para teléfono y reloj que se publican fuera de Google Play hacen que Android pida permitir apps desconocidas desde una fuente, y pueden mostrar un aviso de Play Protect sobre el desarrollador. En la [guía de instalación](docs/INSTALL_TRUST-es.md) se explica qué es cada aviso, por qué aparece y exactamente qué tocar. La misma app en Google Play está firmada por Play App Signing y no muestra ninguno de estos avisos.

Para seguir automáticamente los APK firmados para teléfono de GitHub Releases con [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D), añade `https://github.com/SerZhyAle/Filler_Android` con el filtro de APK `^filler-phone-.*\.apk$` (o `^filler-wear-.*\.apk$` en Wear OS). Consulta la [guía de instalación](docs/INSTALL_TRUST-es.md) para los avisos de Android sobre apps desconocidas y Play Protect.

## Contacto

Correo electrónico [sza@ukr.net](mailto:sza@ukr.net), GitHub [SerZhyAle](https://github.com/SerZhyAle). Las preguntas y los informes de errores son bienvenidos como [issues de GitHub](https://github.com/SerZhyAle/Filler_Android/issues).

Este proyecto se desarrolla con mucha ayuda de IA; el autor revisa cada cambio.

## Licencia

MIT - consulta [LICENSE](LICENSE).

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/es.json. Never edit it by hand. -->

# Filler для Android

<!-- languages -->
Языки: [English](README.md) - Русский - [Українська](README_uk.md) - [Deutsch](README_de.md) - [Italiano](README_it.md) - [Español](README_es.md) - [Français](README_fr.md) - [Português](README_pt.md) - [العربية](README_ar.md) - [हिन्दी](README_hi.md) - [বাংলা](README_bn.md) - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

Filler заполняет свободное место накопителя временными файлами и затем снова удаляет их. Выберите встроенную память, карту памяти или папку на них; Filler показывает измеренное свободное место и часть, которую оставляет свободной для системы, записывает до подтверждённого объёма - показывая, сколько записано, процент и оставшееся время - и удаляет все созданные им файлы после завершения, остановки, ошибки записи, перезапуска или извлечения карты памяти. Ваши собственные файлы остаются как есть. На телефоне заполнение также работает по расписанию: в заданное время и с выбранным интервалом при закрытом приложении, даже после перезапуска, оставляя свободным выбранный запас (по умолчанию 1 ГБ), с записью каждого запуска в историю, а также изменяемый по размеру виджет на главном экране со счётчиком активных расписаний, последним статусом, ближайшими запусками и кнопками «Запустить все» и «Приостановить/Возобновить». Один идентификатор приложения, `com.sza.filler`, охватывает приложение для Android и приложение для Wear OS.

Это заполнение локального накопителя (Filler) из FastMediaSorter в виде отдельного приложения и самостоятельный продукт: у него нет общего кода приложения с другими продуктами семейства, только опубликованные контракты.

Чтобы вернуться в собственную папку Filler на телефоне, нажмите «Использовать папку приложения».

## Сборка

При установленных JDK и Android SDK команда `./gradlew :phone:assembleDebug :wear:assembleDebug` собирает отладочные APK приложения для телефона и приложения для часов. Откуда взялся продукт: [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md).

## Конфиденциальность

Разработчик не получает никаких ваших данных: ни учётной записи, ни аналитики, ни рекламы, ни отслеживания. Filler не имеет доступа в интернет, поэтому ничто не покидает устройство; приложение для телефона запрашивает только то, что нужно, чтобы заполнение по расписанию запускалось вовремя при закрытом приложении, а приложение для часов - только то, что нужно, чтобы заполнение продолжалось при погасшем экране. Полный текст: [политика конфиденциальности](https://serzhyale.github.io/Filler_Android/privacy-ru.html).

## Установка APK из GitHub Releases или SourceForge

Подписанные APK для телефона и часов, опубликованные вне Google Play, приводят к тому, что Android просит разрешить неизвестные приложения из одного источника и может показать уведомление Play Protect о разработчике. Что означает каждый запрос, почему он появляется и что именно нажать, описано в [инструкции по установке](docs/INSTALL_TRUST-ru.md). То же приложение в Google Play подписано через Play App Signing и ни одного из этих запросов не вызывает.

Чтобы автоматически отслеживать подписанные APK для телефона из GitHub Releases через [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D), добавьте `https://github.com/SerZhyAle/Filler_Android` с фильтром APK `^filler-phone-.*\.apk$` (или `^filler-wear-.*\.apk$` для Wear OS). Что значат запросы Android о неизвестных приложениях и Play Protect, описано в [инструкции по установке](docs/INSTALL_TRUST-ru.md).

## Контакты

Почта [sza@ukr.net](mailto:sza@ukr.net), GitHub [SerZhyAle](https://github.com/SerZhyAle). Вопросы и сообщения об ошибках принимаются в [GitHub issues](https://github.com/SerZhyAle/Filler_Android/issues).

Этот проект разрабатывается при активной помощи ИИ; каждое изменение проверяет автор.

## Лицензия

MIT - см. [LICENSE](LICENSE).

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/ru.json. Never edit it by hand. -->

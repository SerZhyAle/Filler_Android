# Filler для Android

<!-- languages -->
Мови: [English](README.md) - [Русский](README_ru.md) - Українська - [Deutsch](README_de.md) - [Italiano](README_it.md) - [Español](README_es.md) - [Français](README_fr.md) - [Português](README_pt.md) - [العربية](README_ar.md) - [हिन्दी](README_hi.md) - [বাংলা](README_bn.md) - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

Filler заповнює вільне місце накопичувача тимчасовими файлами, а потім знову видаляє їх. Виберіть вбудовану пам'ять, картку пам'яті або папку на них; Filler показує виміряне вільне місце й частину, яку залишає вільною для системи, записує до підтвердженого обсягу - показуючи, скільки записано, відсоток і час, що залишився - і видаляє всі створені ним файли після завершення, зупинки, помилки запису, перезапуску або виймання картки пам'яті. Ваші власні файли залишаються як є. На телефоні заповнення також працює за розкладом: у заданий час і з вибраним інтервалом за закритого застосунку, навіть після перезапуску, залишаючи вільним вибраний запас (за замовчуванням 1 ГБ), із записом кожного запуску в історію, а також змінюваний за розміром віджет на головному екрані з лічильником активних розкладів, останнім статусом, найближчими запусками та кнопками «Запустити всі» й «Призупинити/Відновити». Один ідентифікатор застосунку, `com.sza.filler`, охоплює застосунок для Android і застосунок для Wear OS.

Це заповнення локального накопичувача (Filler) із FastMediaSorter у вигляді окремого застосунку та самостійний продукт: він не має спільного коду застосунку з іншими продуктами родини, лише опубліковані контракти.

Щоб повернутися до власної теки Filler на телефоні, натисніть «Використати теку застосунку».

## Збирання

Із встановленими JDK та Android SDK команда `./gradlew :phone:assembleDebug :wear:assembleDebug` збирає налагоджувальні APK застосунку для телефона та застосунку для годинника. Звідки походить продукт: [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md).

## Конфіденційність

Розробник не отримує жодних ваших даних: ні облікового запису, ні аналітики, ні реклами, ні відстеження. Filler не має доступу до інтернету, тому ніщо не залишає пристрій; застосунок для телефона запитує лише те, що потрібно, щоб заповнення за розкладом запускалося вчасно із закритим застосунком, а застосунок для годинника - лише те, що потрібно, щоб заповнення тривало із згаслим екраном. Повний текст: [політика конфіденційності](https://serzhyale.github.io/Filler_Android/privacy-uk.html).

## Встановлення APK із GitHub Releases або SourceForge

Підписані APK для телефона та годинника, опубліковані поза Google Play, призводять до того, що Android просить дозволити невідомі застосунки з одного джерела і може показати повідомлення Play Protect про розробника. Що означає кожен запит, чому він з'являється і що саме натиснути, описано в [інструкції зі встановлення](docs/INSTALL_TRUST-uk.md). Той самий застосунок у Google Play підписано через Play App Signing, і жодного з цих запитів він не викликає.

Щоб автоматично відстежувати підписані APK для телефона з GitHub Releases через [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D), додайте `https://github.com/SerZhyAle/Filler_Android` із фільтром APK `^filler-phone-.*\.apk$` (або `^filler-wear-.*\.apk$` для Wear OS). Що означають запити Android про невідомі застосунки та Play Protect, описано в [інструкції зі встановлення](docs/INSTALL_TRUST-uk.md).

## Контакти

Пошта [sza@ukr.net](mailto:sza@ukr.net), GitHub [SerZhyAle](https://github.com/SerZhyAle). Запитання та повідомлення про помилки приймаються в [GitHub issues](https://github.com/SerZhyAle/Filler_Android/issues).

Цей проєкт розробляється за активної допомоги ШІ; кожну зміну перевіряє автор.

## Ліцензія

MIT - див. [LICENSE](LICENSE).

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/uk.json. Never edit it by hand. -->

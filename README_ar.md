# Filler لنظام Android

<!-- languages -->
اللغات: [English](README.md) - [Русский](README_ru.md) - [Українська](README_uk.md) - [Deutsch](README_de.md) - [Italiano](README_it.md) - [Español](README_es.md) - [Français](README_fr.md) - [Português](README_pt.md) - العربية - [हिन्दी](README_hi.md) - [বাংলা](README_bn.md) - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

يملأ Filler المساحة الفارغة على جهاز التخزين بملفات مؤقتة ثم يحذفها مجدداً. تختار وحدة التخزين الداخلية أو بطاقة الذاكرة أو مجلداً عليها؛ يعرض Filler المساحة الفارغة التي قاسها والجزء الذي يبقيه فارغاً للنظام، ويكتب حتى المقدار الذي تؤكده مع عرض ما كُتب والنسبة والوقت المتبقي، ويحذف كل ملف كتبه - بعد انتهاء التشغيل أو إيقافه أو خطأ في الكتابة أو إعادة التشغيل أو إزالة بطاقة الذاكرة. تبقى ملفاتك الخاصة كما هي. على الهاتف يعمل الملء أيضاً وفق جدول: في وقت بدء وفاصل زمني محددين عند إغلاق التطبيق، حتى بعد إعادة التشغيل، مع إبقاء الاحتياطي الذي اخترته فارغاً (1 GB افتراضياً) وإدراج كل تشغيل في السجل، مع أداة قابلة لتغيير الحجم على الشاشة الرئيسية تعرض عدد النشطة وآخر حالة والتشغيلات القادمة وأزرار تشغيل الكل وإيقاف/استئناف. معرّف تطبيق واحد، `com.sza.filler`، يغطي تطبيق Android وتطبيق Wear OS.

إنه Filler الخاص بالتخزين المحلي في FastMediaSorter وقد صار تطبيقًا قائمًا بذاته، ومنتجًا مستقلًا: لا يشترك في أي شيفرة تطبيق مع منتجات العائلة الأخرى، بل في العقود المنشورة فقط.

على الهاتف، اضغط على «استخدام مجلد التطبيق» للعودة إلى مجلد Filler الخاص.

## البناء

بعد تثبيت JDK وAndroid SDK، يبني الأمر `./gradlew :phone:assembleDebug :wear:assembleDebug` ملفات APK للتنقيح لتطبيق الهاتف وتطبيق الساعة. من أين جاء المنتج: [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md).

## الخصوصية

لا يتلقى المطوّر أيًا من بياناتك: لا حساب ولا تحليلات ولا إعلانات ولا تتبع. ليس لدى Filler وصول إلى الإنترنت، لذلك لا شيء يغادر الجهاز؛ لا يطلب تطبيق الهاتف إلا ما يشغّل الملء المجدول في وقته والتطبيق مغلق، ولا يطلب تطبيق الساعة إلا ما يُبقي الملء مستمرًا أثناء انطفاء شاشتها. السياسة الكاملة: [سياسة الخصوصية](https://serzhyale.github.io/Filler_Android/privacy-ar.html).

## تثبيت ملف APK من GitHub Releases أو SourceForge

تجعل ملفات APK الموقّعة للهاتف والساعة المنشورة خارج Google Play نظامَ Android يطلب السماح بالتطبيقات غير المعروفة من مصدر واحد، وقد تعرض إشعارًا من Play Protect بشأن المطوّر. تجد في [دليل التثبيت](docs/INSTALL_TRUST-ar.md) ما هي كل مطالبة، ولماذا تظهر، وعلى ماذا تضغط بالضبط. أما التطبيق نفسه على Google Play فموقّع عبر Play App Signing ولا تظهر معه أي من هذه المطالبات.

لمتابعة ملفات APK الموقّعة للهاتف من GitHub Releases تلقائيًا عبر [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D)، أضف `https://github.com/SerZhyAle/Filler_Android` مع مرشّح APK `^filler-phone-.*\.apk$` (أو `^filler-wear-.*\.apk$` على Wear OS). راجع [دليل التثبيت](docs/INSTALL_TRUST-ar.md) لمعرفة مطالبات Android الخاصة بالتطبيقات غير المعروفة وPlay Protect.

## التواصل

البريد الإلكتروني [sza@ukr.net](mailto:sza@ukr.net)، وعلى GitHub [SerZhyAle](https://github.com/SerZhyAle). نرحّب بالأسئلة وبلاغات الأخطاء في [مشكلات GitHub](https://github.com/SerZhyAle/Filler_Android/issues).

يُطوَّر هذا المشروع بمساعدة كبيرة من الذكاء الاصطناعي؛ ويراجع المؤلف كل تغيير.

## الترخيص

MIT - راجع [LICENSE](LICENSE).

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/ar.json. Never edit it by hand. -->

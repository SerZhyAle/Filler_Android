# Android کے لیے Filler

<!-- languages -->
زبانیں: [English](README.md) - [Русский](README_ru.md) - [Українська](README_uk.md) - [Deutsch](README_de.md) - [Italiano](README_it.md) - [Español](README_es.md) - [Français](README_fr.md) - [Português](README_pt.md) - [العربية](README_ar.md) - [हिन्दी](README_hi.md) - [বাংলা](README_bn.md) - اردو - [简体中文](README_zh.md)
<!-- /languages -->

Filler اسٹوریج ڈیوائس کی خالی جگہ عارضی فائلوں سے بھرتا ہے اور پھر انہیں حذف کر دیتا ہے۔ آپ اندرونی اسٹوریج یا میموری کارڈ، یا اس پر کوئی فولڈر منتخب کرتے ہیں؛ Filler ناپی گئی خالی جگہ اور وہ حصہ دکھاتا ہے جو وہ سسٹم کے لیے خالی رکھتا ہے، آپ کی تصدیق کردہ مقدار تک لکھتا ہے - لکھی گئی مقدار، فیصد اور باقی وقت سامنے رکھتے ہوئے - اور اپنی لکھی ہوئی ہر فائل حذف کر دیتا ہے: رن مکمل ہونے، روکے جانے، لکھنے کی خرابی، ری اسٹارٹ یا میموری کارڈ نکالے جانے کے بعد۔ آپ کی اپنی فائلیں جیسی ہیں ویسی ہی رہتی ہیں۔ فون پر بھرنا شیڈول پر بھی چلتا ہے: ایپ بند ہونے پر مقررہ وقتِ آغاز اور وقفے پر، حتیٰ کہ ری اسٹارٹ کے بعد بھی، آپ کا منتخب کردہ ریزرو خالی رکھتے ہوئے (طے شدہ 1 GB)، اور ہر رن ہسٹری میں درج ہوتا ہے، نیز ہوم اسکرین پر سائز بدلنے والا ویجیٹ فعال تعداد، آخری حیثیت، آنے والے رنز، سب چلائیں اور روکیں/دوبارہ شروع کریں دکھاتا ہے۔ ایک ہی ایپلیکیشن آئی ڈی، `com.sza.filler`، Android ایپ اور Wear OS ایپ دونوں کا احاطہ کرتی ہے۔

یہ FastMediaSorter کا مقامی اسٹوریج والا Filler ہے جو اب اپنی الگ ایپ ہے، اور ایک آزاد پروڈکٹ ہے: یہ اپنے خاندان کی دوسری مصنوعات کے ساتھ کوئی ایپلیکیشن کوڈ شیئر نہیں کرتا، صرف شائع شدہ معاہدے۔

فون پر Filler کے اپنے فولڈر پر واپس جانے کے لیے «ایپ کا فولڈر استعمال کریں» پر ٹیپ کریں۔

## بلڈ کرنا

JDK اور Android SDK انسٹال ہوں تو `./gradlew :phone:assembleDebug :wear:assembleDebug` فون ایپ اور گھڑی ایپ کی ڈیبگ APK فائلیں بناتا ہے۔ یہ پروڈکٹ کہاں سے آیا: [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md)۔

## رازداری

ڈیولپر کو آپ کا کوئی ڈیٹا نہیں ملتا: نہ کوئی اکاؤنٹ، نہ تجزیات، نہ اشتہارات، نہ ٹریکنگ۔ Filler کو انٹرنیٹ تک رسائی نہیں ہے، اس لیے کچھ بھی آلے سے باہر نہیں جاتا؛ فون ایپ صرف وہی مانگتی ہے جس سے شیڈول شدہ بھرنا ایپ بند ہونے پر وقت پر چلے، اور گھڑی ایپ صرف وہی جس سے اسکرین بند ہونے پر بھرنا جاری رہے۔ مکمل پالیسی: [رازداری کی پالیسی](https://serzhyale.github.io/Filler_Android/privacy-ur.html)۔

## GitHub Releases یا SourceForge سے APK انسٹال کرنا

Google Play سے باہر شائع کی گئی فون اور گھڑی کی دستخط شدہ APK فائلوں پر Android ایک ذریعے سے نامعلوم ایپس کی اجازت مانگتا ہے اور ڈیولپر کے بارے میں Play Protect کا نوٹس دکھا سکتا ہے۔ ہر پیغام کیا ہے، کیوں آتا ہے اور بالکل کہاں ٹیپ کرنا ہے، یہ [انسٹال گائیڈ](docs/INSTALL_TRUST-ur.md) میں ہے۔ Google Play پر موجود یہی ایپ Play App Signing سے دستخط شدہ ہے اور اس کے ساتھ ان میں سے کوئی پیغام نہیں آتا۔

[Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D) کے ذریعے GitHub Releases کی دستخط شدہ فون APK فائلوں کو خودکار طور پر ٹریک کرنے کے لیے APK فلٹر `^filler-phone-.*\.apk$` (یا Wear OS پر `^filler-wear-.*\.apk$`) کے ساتھ `https://github.com/SerZhyAle/Filler_Android` شامل کریں۔ Android کے نامعلوم ایپس اور Play Protect کے پیغامات کے لیے [انسٹال گائیڈ](docs/INSTALL_TRUST-ur.md) دیکھیں۔

## رابطہ

ای میل [sza@ukr.net](mailto:sza@ukr.net)، GitHub [SerZhyAle](https://github.com/SerZhyAle)۔ سوالات اور بگ رپورٹس [GitHub ایشوز](https://github.com/SerZhyAle/Filler_Android/issues) کے طور پر خوش آمدید ہیں۔

یہ پروجیکٹ AI کی بھرپور مدد سے تیار کیا جاتا ہے؛ مصنف ہر تبدیلی کا جائزہ لیتا ہے۔

## لائسنس

MIT - [LICENSE](LICENSE) دیکھیں۔

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/ur.json. Never edit it by hand. -->

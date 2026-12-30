# Android के लिए Filler

<!-- languages -->
भाषाएँ: [English](README.md) - [Русский](README_ru.md) - [Українська](README_uk.md) - [Deutsch](README_de.md) - [Italiano](README_it.md) - [Español](README_es.md) - [Français](README_fr.md) - [Português](README_pt.md) - [العربية](README_ar.md) - हिन्दी - [বাংলা](README_bn.md) - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

Filler किसी स्टोरेज डिवाइस के खाली स्थान को अस्थायी फ़ाइलों से भरता है और फिर उन्हें हटा देता है। आप अंतर्निर्मित स्टोरेज या मेमोरी कार्ड, या उस पर कोई फ़ोल्डर चुनते हैं; Filler मापा गया खाली स्थान और सिस्टम के लिए रखा गया हिस्सा दिखाता है, आपकी पुष्टि की गई मात्रा तक लिखता है - लिखी गई मात्रा, प्रतिशत और शेष समय दिखाते हुए - और अपनी लिखी हर फ़ाइल को हटा देता है: कार्य पूरा होने, रोकने, लिखने की त्रुटि, रीस्टार्ट या मेमोरी कार्ड निकालने के बाद। आपकी अपनी फ़ाइलें वैसी ही रहती हैं। फ़ोन पर भराव शेड्यूल के अनुसार भी चलता है: ऐप बंद होने पर निर्धारित प्रारंभ समय और अंतराल पर, रीस्टार्ट के बाद भी, आपका चुना हुआ आरक्षित स्थान खाली रखते हुए (डिफ़ॉल्ट 1 GB), और हर रन इतिहास में दर्ज होता है, साथ ही एक आकार बदलने योग्य होम-स्क्रीन विजेट सक्रिय गिनती, अंतिम स्थिति, आगामी रन, सभी चलाएँ और रोकें/फिर से शुरू करें दिखाता है। एक ही एप्लिकेशन आईडी, `com.sza.filler`, Android ऐप और Wear OS ऐप दोनों को कवर करता है।

यह FastMediaSorter का लोकल-स्टोरेज वाला Filler है, अपने अलग ऐप के रूप में, और एक स्वतंत्र प्रोडक्ट है: यह इस परिवार के दूसरे प्रोडक्ट के साथ कोई एप्लिकेशन कोड साझा नहीं करता, केवल प्रकाशित अनुबंध साझा करता है।

फ़ोन पर Filler के अपने फ़ोल्डर में लौटने के लिए «ऐप का फ़ोल्डर इस्तेमाल करें» पर टैप करें।

## बिल्ड करना

JDK और Android SDK इंस्टॉल होने पर, `./gradlew :phone:assembleDebug :wear:assembleDebug` फ़ोन ऐप और घड़ी के ऐप के डीबग APK बनाता है। यह प्रोडक्ट कहाँ से आया: [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md)।

## निजता

डेवलपर को आपका कोई डेटा नहीं मिलता: न कोई खाता, न एनालिटिक्स, न विज्ञापन, न ट्रैकिंग। Filler के पास इंटरनेट एक्सेस नहीं है, इसलिए डिवाइस से कुछ भी बाहर नहीं जाता; फ़ोन ऐप केवल वही माँगता है जिससे शेड्यूल किया गया भरना ऐप बंद होने पर भी समय पर चले, और घड़ी का ऐप केवल वही जिससे उसकी स्क्रीन बंद रहने पर भी भरना चलता रहे। पूरी नीति: [निजता नीति](https://serzhyale.github.io/Filler_Android/privacy-hi.html)।

## GitHub Releases या SourceForge से APK इंस्टॉल करना

Google Play के बाहर प्रकाशित, साइन किए हुए फ़ोन और घड़ी के APK के कारण Android एक स्रोत से अज्ञात ऐप की अनुमति माँगता है और डेवलपर के बारे में Play Protect की सूचना भी दिखा सकता है। हर संदेश क्या है, क्यों दिखता है और ठीक-ठीक किस पर टैप करना है, यह [इंस्टॉल गाइड](docs/INSTALL_TRUST-hi.md) में है। Google Play पर यही ऐप Play App Signing से साइन होता है और उसमें इनमें से कोई संदेश नहीं आता।

[Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D) के साथ GitHub Releases के साइन किए हुए फ़ोन APK को अपने आप ट्रैक करने के लिए, APK फ़िल्टर `^filler-phone-.*\.apk$` (या Wear OS पर `^filler-wear-.*\.apk$`) के साथ `https://github.com/SerZhyAle/Filler_Android` जोड़ें। Android के अज्ञात ऐप और Play Protect संदेशों के लिए [इंस्टॉल गाइड](docs/INSTALL_TRUST-hi.md) देखें।

## संपर्क

ईमेल [sza@ukr.net](mailto:sza@ukr.net), GitHub [SerZhyAle](https://github.com/SerZhyAle)। सवाल और बग रिपोर्ट [GitHub issues](https://github.com/SerZhyAle/Filler_Android/issues) के रूप में भेज सकते हैं।

यह प्रोजेक्ट AI की भरपूर मदद से विकसित किया जाता है; हर बदलाव की समीक्षा लेखक करता है।

## लाइसेंस

MIT - [LICENSE](LICENSE) देखें।

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/hi.json. Never edit it by hand. -->

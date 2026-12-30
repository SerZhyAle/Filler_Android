# Android-এর জন্য Filler

<!-- languages -->
ভাষা: [English](README.md) - [Русский](README_ru.md) - [Українська](README_uk.md) - [Deutsch](README_de.md) - [Italiano](README_it.md) - [Español](README_es.md) - [Français](README_fr.md) - [Português](README_pt.md) - [العربية](README_ar.md) - [हिन्दी](README_hi.md) - বাংলা - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

Filler স্টোরেজ ডিভাইসের ফাঁকা জায়গা অস্থায়ী ফাইল দিয়ে পূর্ণ করে এবং তারপর আবার সেগুলো মুছে ফেলে। আপনি বিল্ট-ইন স্টোরেজ বা মেমরি কার্ড অথবা তার ওপরের কোনো ফোল্ডার বেছে নেন; Filler মাপা ফাঁকা জায়গা ও সিস্টেমের জন্য রাখা অংশ দেখায়, আপনার নিশ্চিত করা পরিমাণ পর্যন্ত লেখে - কতটা লেখা হয়েছে, শতাংশ ও বাকি সময় দেখিয়ে - এবং নিজের লেখা প্রতিটি ফাইল মুছে ফেলে: কাজ শেষ হলে, থামালে, লেখার ত্রুটি হলে, রিস্টার্টের পর বা মেমরি কার্ড খুলে নিলে। আপনার নিজের ফাইল যেমন আছে তেমনই থাকে। ফোনে ফিলার সময়সূচি অনুযায়ীও চলে: অ্যাপ বন্ধ থাকলেও নির্ধারিত শুরুর সময় ও ব্যবধানে, এমনকি রিস্টার্টের পরেও, আপনার বেছে নেওয়া রিজার্ভ ফাঁকা রেখে (ডিফল্ট 1 GB) এবং প্রতিটি চালানো ইতিহাসে নথিভুক্ত করে, সাথে আকার পরিবর্তনযোগ্য হোম-স্ক্রিন উইজেটে সক্রিয় সংখ্যা, সর্বশেষ অবস্থা, আসন্ন চালানো, সব চালান এবং বিরতি/পুনরায় চালু দেখায়। একটি অ্যাপ্লিকেশন আইডি, `com.sza.filler`, Android অ্যাপ এবং Wear OS অ্যাপ উভয়কেই অন্তর্ভুক্ত করে।

এটি FastMediaSorter-এর লোকাল-স্টোরেজ Filler, নিজস্ব আলাদা অ্যাপ হিসেবে, এবং একটি স্বাধীন পণ্য: পরিবারের অন্য পণ্যগুলোর সঙ্গে এটি কোনো অ্যাপ্লিকেশন কোড ভাগ করে না, শুধু প্রকাশিত চুক্তিগুলো ভাগ করে।

ফোনে Filler-এর নিজস্ব ফোল্ডারে ফিরতে «অ্যাপের ফোল্ডার ব্যবহার করুন» ট্যাপ করুন।

## বিল্ড করা

JDK ও Android SDK ইনস্টল থাকলে `./gradlew :phone:assembleDebug :wear:assembleDebug` ফোনের অ্যাপ ও ঘড়ির অ্যাপের ডিবাগ APK তৈরি করে। পণ্যটি কোথা থেকে এসেছে: [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md)।

## গোপনীয়তা

ডেভেলপার আপনার কোনো ডেটা পান না: কোনো অ্যাকাউন্ট নেই, অ্যানালিটিক্স নেই, বিজ্ঞাপন নেই, ট্র্যাকিং নেই। Filler-এর কোনো ইন্টারনেট অ্যাক্সেস নেই, তাই ডিভাইস থেকে কিছুই বাইরে যায় না; ফোনের অ্যাপটি শুধু সেটুকুই চায় যাতে অ্যাপ বন্ধ থাকলেও নির্ধারিত ভরা সময়মতো চলে, আর ঘড়ির অ্যাপটি শুধু সেটুকুই যাতে তার স্ক্রিন অন্ধকার থাকলেও ভরা চলতে থাকে। সম্পূর্ণ নীতি: [গোপনীয়তা নীতি](https://serzhyale.github.io/Filler_Android/privacy-bn.html)।

## GitHub Releases বা SourceForge থেকে APK ইনস্টল করা

Google Play-এর বাইরে প্রকাশিত সাইন করা ফোন ও ঘড়ির APK-এর ক্ষেত্রে Android একটি উৎস থেকে অজানা অ্যাপের অনুমতি চায় এবং ডেভেলপার সম্পর্কে Play Protect-এর একটি বিজ্ঞপ্তিও দেখাতে পারে। প্রতিটি বার্তা কী, কেন দেখা যায় এবং ঠিক কোথায় ট্যাপ করতে হবে, তা [ইনস্টল নির্দেশিকা](docs/INSTALL_TRUST-bn.md)-য় আছে। Google Play-তে থাকা একই অ্যাপ Play App Signing দিয়ে সাইন করা এবং তাতে এসব বার্তার কোনোটিই আসে না।

[Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D) দিয়ে GitHub Releases-এর সাইন করা ফোন APK স্বয়ংক্রিয়ভাবে অনুসরণ করতে, `^filler-phone-.*\.apk$` (অথবা Wear OS-এ `^filler-wear-.*\.apk$`) APK ফিল্টারসহ `https://github.com/SerZhyAle/Filler_Android` যোগ করুন। Android-এর অজানা অ্যাপ এবং Play Protect বার্তাগুলির জন্য [ইনস্টল নির্দেশিকা](docs/INSTALL_TRUST-bn.md) দেখুন।

## যোগাযোগ

ইমেইল [sza@ukr.net](mailto:sza@ukr.net), GitHub [SerZhyAle](https://github.com/SerZhyAle)। প্রশ্ন ও বাগ রিপোর্ট [GitHub issues](https://github.com/SerZhyAle/Filler_Android/issues) হিসেবে পাঠাতে পারেন।

এই প্রকল্প AI-এর ব্যাপক সহায়তায় তৈরি করা হয়; লেখক প্রতিটি পরিবর্তন পর্যালোচনা করেন।

## লাইসেন্স

MIT - [LICENSE](LICENSE) দেখুন।

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/bn.json. Never edit it by hand. -->

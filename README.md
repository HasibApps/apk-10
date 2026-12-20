# AutoClicker — Auto Copy Link Clicker

Android-এর জন্য floating auto-clicker, যা আপনার নির্ধারিত বাটনের লেখা শনাক্ত করে স্বয়ংক্রিয়ভাবে ট্যাপ করে। যেমন **Copy Link**।

[![Latest Release](https://img.shields.io/github/v/release/HasibApps/apk-10?display_name=tag)](https://github.com/HasibApps/apk-10/releases/latest)
[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)](#প্রয়োজনীয়তা)

## APK ডাউনলোড

**সর্বশেষ স্বাক্ষরিত APK:** [AutoClicker-3.0.1.apk ডাউনলোড করুন](https://github.com/HasibApps/apk-10/releases/download/v3.0.1/AutoClicker-3.0.1.apk)
**সব রিলিজ দেখুন:** [GitHub Releases](https://github.com/HasibApps/apk-10/releases)

> রিলিজ তৈরি হওয়ার পর উপরের ডাউনলোড লিংকটি কাজ করবে। APK ইনস্টল করতে Android-এ “Install unknown apps” অনুমতি দিতে হতে পারে।

### ডাউনলোড লিংক কপি

নিচের লিংকটি নির্বাচন করে কপি করুন:

```text
https://github.com/HasibApps/apk-10/releases/download/v3.0.1/AutoClicker-3.0.1.apk
```

> GitHub-এর README ভিউ নিরাপত্তার কারণে JavaScript/`onclick` চালায় না; তাই এখানে কার্যকর clipboard-copy বাটন এমবেড করা সম্ভব নয়। উপরের লিংকটি ট্যাপ/নির্বাচন করে কপি করুন।

## অ্যাপের বিবরণ

- **অ্যাপের নাম:** AutoClicker
- **প্যাকেজ আইডি:** `com.autoclick.hasib`
- **ভার্সন:** 3.0 (`versionCode` 3)
- **সর্বনিম্ন Android:** Android 7.0 / API 24
- **টার্গেট Android:** Android 16 / API 36
- **বিল্ড:** GitHub Actions-এ তৈরি signed release APK

## প্রধান ফিচার

- **লেখা-ভিত্তিক অটো-ট্যাপ:** পছন্দের বাটনের লেখা (যেমন “Copy Link”) সেট করে সেটি শনাক্ত হলে ট্যাপ করান।
- **কাস্টম টার্গেট ও গতি:** টার্গেট বাটনের keyword এবং click interval সেট করে Apply করুন।
- **ফ্লোটিং কন্ট্রোলার:** অন্য অ্যাপের ওপর ভাসমান উইজেট থেকে অটো-ক্লিকার চালু/বন্ধ ও নিয়ন্ত্রণ করুন।
- **Accessibility gesture engine:** Android Accessibility Service ব্যবহার করে দৃশ্যমান UI-তে gesture পাঠায়।
- **লাইভ টেস্ট সিমুলেটর:** অ্যাপের ভেতরের “Copy Link” টেস্ট বাটনে স্বয়ংক্রিয় শনাক্তকরণ পরীক্ষা করুন।
- **সেভ করা লিংক:** কপি হওয়া লিংক সংরক্ষণ ও ব্যবস্থাপনার সুবিধা।
- **নোট:** প্রয়োজনীয় তথ্য বা লিংক নোট হিসেবে রাখুন।
- **Shizuku সহায়তা:** সামঞ্জস্যপূর্ণ ডিভাইসে Shizuku integration উপলভ্য।
- **রিসেট সুবিধা:** সেভ করা সেটিংস, কাউন্টার ও ক্যাশ মুছে অ্যাপ force-stop করুন।

## প্রথমবার সেটআপ

1. APK ডাউনলোড করে ইনস্টল করুন।
2. অ্যাপ খুলে **Overlay permission** দিন—ফ্লোটিং উইজেট দেখানোর জন্য।
3. **Accessibility Service** চালু করুন—টার্গেট UI শনাক্ত ও ট্যাপ করার জন্য।
4. টার্গেট বাটনের লেখা ও click interval নির্ধারণ করে **Apply Settings** চাপুন।
5. ফ্লোটিং উইজেট চালু করে কাঙ্ক্ষিত অ্যাপে ব্যবহার করুন; আগে লাইভ টেস্টে যাচাই করতে পারেন।

## প্রয়োজনীয়তা ও গোপনীয়তা

Android 7.0 (API 24) বা তার পরের সংস্করণ প্রয়োজন। অটো-ক্লিক ফিচার চালাতে ব্যবহারকারীকে নিজে থেকে Accessibility এবং overlay অনুমতি দিতে হবে। Accessibility ব্যবহার করে স্ক্রিনের UI লেখা শনাক্ত ও নির্ধারিত gesture পাঠানো হয়—বিশ্বস্ত অ্যাপেই ব্যবহার করুন। এই টুলের মাধ্যমে কোনো অ্যাপের নিয়ম ভঙ্গ, অননুমোদিত কাজ বা প্রতারণা করবেন না।

## বিল্ড

GitHub Actions workflow `Build and Release Signed APK` `v*` tag push হলে signed release APK তৈরি করে এবং GitHub Release-এ প্রকাশ করে। ম্যানুয়াল build-এর জন্য workflow dispatch ব্যবহার করুন। Signing keystore ও password GitHub Actions secrets-এ রাখা হয়; সেগুলো repository-তে অন্তর্ভুক্ত নয়।

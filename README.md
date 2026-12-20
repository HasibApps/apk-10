# AutoClicker — Auto Copy Link Clicker

Android-এর floating controller দিয়ে নির্দিষ্ট লেখা-যুক্ত বাটন খুঁজে স্বয়ংক্রিয়ভাবে ট্যাপ করা এবং কপি করা Google Drive ও YouTube ভিডিও লিংক সাজিয়ে রাখার অ্যাপ।

## APK ডাউনলোড

[⬇️ AutoClicker v2.0 APK ডাউনলোড করুন](https://github.com/HasibApps/apk-10/releases/download/v2.0/AutoClicker-v2.0.apk) · [রিলিজ ও SHA-256](https://github.com/HasibApps/apk-10/releases/tag/v2.0)

লিংক কপি করতে নিচের code block-এর উপরের ডান দিকের GitHub **Copy** আইকনে ক্লিক করুন:

```text
https://github.com/HasibApps/apk-10/releases/download/v2.0/AutoClicker-v2.0.apk
```

> GitHub README নিজস্ব JavaScript চালায় না, তাই আলাদা কাস্টম copy button-এর বদলে GitHub-এর code-block copy নিয়ন্ত্রণ ব্যবহার করা হয়েছে। লিংকটি release সফল হলে কাজ করবে।

| তথ্য | বিবরণ |
|---|---|
| অ্যাপের নাম | AutoClicker |
| সংস্করণ | 2.0 (version code 2) |
| প্যাকেজ | `com.aistudio.autoclicker.xrkz` |
| Android | 7.0 / API 24 বা নতুন |
| APK | Release build, certificate দিয়ে signed |

## প্রধান ফিচার

- **স্বয়ংক্রিয় ট্যাপ:** Accessibility service ব্যবহার করে নির্দিষ্ট টেক্সটের UI বাটন শনাক্ত ও ক্লিক।
- **কাস্টম টার্গেট ও গতি:** বাটনের লেখা ও ক্লিকের interval পরিবর্তন করা যায় (ন্যূনতম ৫০ মিলিসেকেন্ড)।
- **Floating controller:** অন্য অ্যাপের ওপর ভাসমান নিয়ন্ত্রণ দিয়ে ইঞ্জিন চালু/বন্ধ, কাউন্টার ও নোটে দ্রুত প্রবেশ।
- **লিংক সংগ্রহ:** ক্লিপবোর্ডের Google Drive ও YouTube ভিডিও লিংক আলাদা তালিকায় সংরক্ষণ; পুনরাবৃত্ত লিংক বাদ দেওয়া হয়।
- **Link Notes:** লিংকগুলোর সংখ্যা দেখা, প্রতিটি তালিকা একসঙ্গে কপি বা পরিষ্কার করা যায়।
- **Live test ও reset:** অ্যাপের ভেতর টেস্ট বাটন এবং সেটিংস ও সংরক্ষিত ডেটা রিসেটের সুবিধা।

## ব্যবহার ও অনুমতি

1. APK ডাউনলোড করে ইনস্টল করুন; প্রয়োজনে আপনার Android সেটিংসে ওই উৎস থেকে ইনস্টল অনুমোদন করুন।
2. অ্যাপে **Overlay** এবং **Accessibility Service** অনুমতি দিন; প্রয়োজনে notification অনুমতিও দিন।
3. লক্ষ্য বাটনের লেখা ও interval সেট করুন, floating widget চালু করে ট্যাপ ইঞ্জিন শুরু করুন।
4. নোট আইকন থেকে সংরক্ষিত লিংক দেখুন বা কপি করুন। Android-এর সংস্করণ ও ডিভাইসভেদে background clipboard access সীমিত হতে পারে; প্রয়োজনে অ্যাপে ফিরে clipboard থেকে যুক্ত করুন।

**গোপনীয়তা:** Accessibility অনুমতি স্ক্রিনের UI শনাক্ত ও gesture চালাতে ব্যবহৃত হয়; overlay অন্য অ্যাপের ওপর নিয়ন্ত্রণ দেখায়। Clipboard থেকে সমর্থিত লিংক পড়া ও স্থানীয়ভাবে সংরক্ষণ করা হয়। অনুমতি দেওয়ার আগে সোর্স ও ডিভাইসের সতর্কতা পর্যালোচনা করুন।

## বিল্ড ও সাইনিং

[GitHub Actions workflow](.github/workflows/build-apk.yml) Java 21 ও Gradle দিয়ে release APK তৈরি করে, signature যাচাই করে এবং `v2.0` release-এ APK ও SHA-256 প্রকাশ করে। বিদ্যমান release স্বয়ংক্রিয়ভাবে বদলায় না।

স্থায়ী signing identity-এর জন্য Actions secrets-এ `SIGNING_KEYSTORE_BASE64` (alias `upload`-সহ base64-encoded keystore) এবং `SIGNING_PASSWORD` (store ও key password একই) দিন। দুটোই অনুপস্থিত থাকলে workflow একবার ব্যবহারের জন্য নতুন certificate তৈরি করে; সেই private key সংরক্ষিত হয় না, তাই পরবর্তী build দিয়ে আগের APK in-place update করা যাবে না—uninstall/reinstall প্রয়োজন হতে পারে। Production update-এর জন্য স্থায়ী keystore নিরাপদে backup রাখুন।

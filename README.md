<p align="center"><img src="docs/logo.png" width="120" alt="FlowSync logo"></p>

# FlowSync
**Connect. Automate. Simplify.**

একটা সম্পূর্ণ ফ্রি SMS ফরোয়ার্ডার। কোনো সার্ভার নেই, কোনো বিজ্ঞাপন নেই, কোনো Premium নেই। সব কাজ আপনার ফোনের ভেতরেই হয়।

## যা আছে (v0.2)
- **Rules:** sender/মেসেজ দিয়ে শর্ত (আছে, নেই, হুবহু, শুরু, শেষ, regex), সবগুলো/যেকোনো একটা মিলবে, অগ্রাধিকার
- **গন্তব্য:** একাধিক Telegram (গ্রুপসহ), মোবাইল নম্বর (SMS), HTTPS Webhook; প্রতিটার আলাদা টেস্ট বাটন
- Telegram গ্রুপ supergroup হয়ে ID বদলালে নিজে থেকেই ঠিক করে নেয়
- একই SMS দুবার এলে একবারই পাঠায়
- ইন্টারনেট না থাকলে সারিতে থাকে, নেট এলে **আবার চেষ্টা** (সর্বোচ্চ ৫ বার); ব্যর্থ হলে হাতে **Retry**
- **Activity:** পাঠানো/ব্যর্থ/অপেক্ষমাণ ফিল্টার; ডিফল্টভাবে মেসেজের লেখা জমা রাখে না
- Bot token এনক্রিপ্ট করে রাখা হয় (Android Keystore)
- বাংলা + ইংরেজি, Light + Dark theme

## APK বানানো (কম্পিউটারে কিছু ইনস্টল লাগবে না)
1. GitHub-এ `FlowSync` নামে একটা repo খুলুন।
2. এই ফোল্ডারের সব ফাইল আপলোড করুন (`.github` ফোল্ডারসহ)।
3. repo-র **Actions** ট্যাবে গিয়ে "Build FlowSync APK" চলা শেষ হওয়া পর্যন্ত অপেক্ষা করুন (৫–৮ মিনিট)।
4. সবুজ টিক এলে repo-র **Releases**-এ নতুন বিল্ড নিজে থেকে চলে আসবে। সেখান থেকে APK নামিয়ে ফোনে ইনস্টল করুন।

## প্রথমবার চালানো
1. **হোম**: "অনুমতি দিন" চাপুন, তারপর ব্যাটারি সেটিংসে FlowSync-কে Unrestricted করুন।
2. **সেটিংস**: Bot token আর Chat ID বসিয়ে **সেভ** করুন।
3. **হোম → টেস্ট মেসেজ পাঠান**। Telegram-এ মেসেজ এলেই সব ঠিক আছে।
4. এবার অন্য ফোন থেকে নিজেকে একটা SMS পাঠিয়ে দেখুন।

## (ঐচ্ছিক) প্রতিবার একই key দিয়ে সাইন করা
এটা না করলে প্রতিটা নতুন বিল্ড ইনস্টলের আগে পুরোনো অ্যাপ আনইনস্টল করতে হবে। একবার করে নিলে আপডেট সরাসরি ইনস্টল হবে।
repo-র **Settings → Secrets and variables → Actions**-এ এই চারটা secret যোগ করুন:
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`।
keystore ফাইল কখনো repo-তে আপলোড করবেন না।

## পরের ধাপগুলো
2. Rules engine: sender, contact, keyword, OTP, regex, priority
3. Delivery status, ব্যর্থ মেসেজ হাতে দিয়ে আবার পাঠানো
4. Dual SIM নির্বাচন, roaming, schedule, working hours
5. Email (SMTP), notification forwarding, outgoing SMS, template
6. PIN/Biometric lock, backup & restore
7. Local Wi-Fi PC sync (QR pairing, এনক্রিপ্টেড)

## গোপনীয়তা
FlowSync কোনো সার্ভারে কিছু পাঠায় না। মেসেজ যায় শুধু আপনার নিজের বেছে নেওয়া জায়গায় (আপনার Telegram বট, আপনার দেওয়া নম্বর)। শুধু নিজের ফোনে ব্যবহারের জন্য।

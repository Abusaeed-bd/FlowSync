<p align="center"><img src="docs/logo.png" width="120" alt="FlowSync logo"></p>

# FlowSync
**Connect. Automate. Simplify.**

একটা সম্পূর্ণ ফ্রি SMS ফরোয়ার্ডার। কোনো সার্ভার নেই, কোনো বিজ্ঞাপন নেই, কোনো Premium নেই। সব কাজ আপনার ফোনের ভেতরেই হয়।

## Phase 1-এ যা আছে
- নতুন SMS এলে **Telegram**-এ ফরোয়ার্ড
- **একাধিক মোবাইল নম্বরে** SMS ফরোয়ার্ড (যে সিমে SMS এসেছে সেই সিম থেকেই যায়)
- অ্যাপ বন্ধ থাকলেও কাজ করে (manifest receiver + WorkManager)
- ইন্টারনেট না থাকলে Telegram মেসেজ সারিতে থাকে, নেট এলে **আবার চেষ্টা** করে (সর্বোচ্চ ৮ বার)
- **Activity log**: কী গেল, কী ব্যর্থ হলো (৩০ দিন পর নিজে মুছে যায়)
- চালু/বন্ধ সুইচ, টেস্ট বাটন, ব্যাটারি সেটিংস গাইড
- Bot token এনক্রিপ্ট করে রাখা হয় (Android Keystore)
- বাংলা + ইংরেজি, Light + Dark theme

## APK বানানো (কম্পিউটারে কিছু ইনস্টল লাগবে না)
1. GitHub-এ `FlowSync` নামে একটা repo খুলুন।
2. এই ফোল্ডারের সব ফাইল আপলোড করুন (`.github` ফোল্ডারসহ)।
3. repo-র **Actions** ট্যাবে গিয়ে "Build FlowSync APK" চলা শেষ হওয়া পর্যন্ত অপেক্ষা করুন (৫–৮ মিনিট)।
4. সবুজ টিক এলে রানটা খুলুন। নিচে **Artifacts** থেকে `FlowSync-debug-apk` ডাউনলোড করুন।
5. zip খুলে APK ফোনে ইনস্টল করুন।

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

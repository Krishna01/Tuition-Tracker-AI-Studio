# Google Play Store Release & Compliance Guide — Tuition Tracker

Package name: `com.aistudio.tuitiontracker.mkrqzp`  
Target SDK: `37` | Min SDK: `24` | Version: `1.0` (`versionCode = 1`)

---

## 1. Release Signing Setup

`app/build.gradle.kts` already reads signing credentials from environment variables (no secrets are hardcoded or committed, and `*.jks`, `*.keystore`, and `keystore.properties` are in `.gitignore`):

| Env variable | Purpose | Default / note |
|---|---|---|
| `KEYSTORE_PATH` | Path to your upload keystore | `${rootDir}/my-upload-key.jks` |
| `STORE_PASSWORD` | Keystore password | Required for release signing |
| `KEY_PASSWORD` | Key password | Required for release signing |
| *(key alias)* | Fixed in Gradle | `upload` |

### Generate your upload key (run locally on your computer, store a secure backup!)
```bash
keytool -genkeypair -v \
  -keystore my-upload-key.jks \
  -alias upload \
  -keyalg RSA -keysize 2048 \
  -validity 10000
```

### Build the signed Play Store App Bundle (`.aab`)
```bash
export KEYSTORE_PATH="$PWD/my-upload-key.jks"
export STORE_PASSWORD="YOUR_STORE_PASSWORD"
export KEY_PASSWORD="YOUR_KEY_PASSWORD"
./gradlew :app:bundleRelease
```
Output: `app/build/outputs/bundle/release/app-release.aab`

### Register SHA-1 & SHA-256 in Firebase Console (CRITICAL for Google Sign-In!)
1. Get fingerprints from your upload key:
   ```bash
   keytool -list -v -keystore my-upload-key.jks -alias upload
   ```
2. Add **both** SHA-1 and SHA-256 to **Firebase Console → Project settings → Your Android app (`com.aistudio.tuitiontracker.mkrqzp`)**.
3. After enrolling in **Play App Signing**, also add Google Play’s **App signing key certificate** SHA-1 and SHA-256 from **Play Console → Test and release → App integrity → App signing** to Firebase Console.
4. Re-download `app/google-services.json` if Firebase generates new OAuth clients.

> Never commit `my-upload-key.jks` or share its passwords. Losing the upload key requires requesting a key reset in Play Console.

---

## 2. R8 Code & Resource Shrinking

Enabled in `app/build.gradle.kts` (`buildTypes.release`):
- `isMinifyEnabled = true`
- `isShrinkResources = true`
- Rules file: `app/proguard-rules.pro` (preserves `SourceFile,LineNumberTable`, `@Keep` Firestore models, Firestore annotations, and Credential Manager/Google ID classes).

After building `bundleRelease`, upload the deobfuscation mapping file if Play Console asks (it is usually embedded automatically inside the `.aab`):
- `app/build/outputs/mapping/release/mapping.txt`

**Before releasing to production:** install a release APK/AAB from Internal Testing on a real device and verify:
- Google Sign-In & Sign-Out
- Loading students, attendance, payments, homework, announcements, and chat
- Uploading & opening a homework PDF/image and a payment claim proof
- Switching languages (English, Hindi, Telugu)
- Exporting CSV & PDF receipt
- In-app **Delete account** (test with a disposable parent test account!)

---

## 3. Account Deletion Checklist (Mandatory Play Policy)

- **In-app deletion:** Implemented in navigation drawer (**Delete account**) and on `SetupScreen`. Re-authenticates with Google before deleting Firestore data or the Firebase Auth user.
- **Deploy updated `firestore.rules`:** Remember to deploy the updated `firestore.rules` (which adds owner delete on `/users/{uid}` and teacher delete on `/chats/{sid}` and `/settings/{doc}`) to your live Firebase project before release!
- **Web deletion URL (required by Play Console):** Host a simple public page (GitHub Pages, Firebase Hosting, or Google Sites) containing the **How to Delete Your Account** section from `PRIVACY_POLICY.md` and paste that URL into **Play Console → App content → Data safety → Delete account URL**.

---

## 4. Privacy Policy Hosting

1. Edit the bracketed placeholders in `PRIVACY_POLICY.md` (your name/centre name, public support email if different from `bk.chaitanya01@gmail.com`).
2. Host it on a public HTTPS URL with no login required (e.g., GitHub Pages or Google Sites).
3. Enter that URL in **Play Console → App content → Privacy policy**.

---

## 5. Google Play **Data Safety** Form Answers

> Based on the app’s actual code, Firebase Auth, Cloud Firestore, permissions, and third-party SDKs.

### Overview questions
- **Does your app collect or share any of the required user data types?** → **Yes** (collected; not sold or shared for advertising).
- **Is all of the user data collected by your app encrypted in transit?** → **Yes** (HTTPS/TLS via Firebase Auth & Cloud Firestore).
- **Do you provide a way for users to request that their data is deleted?** → **Yes** (in-app deletion button + email request URL).
- **Does your app follow the Families Policy?** → Check **Target audience** carefully: if you set target age **18+** (teachers & parents managing tuition), keep it out of Designed for Families. If you include minors under 13 as direct users, additional Families Policy obligations apply.

### Data Types — Exact Declarations

| Play Console Category | Data Type | Collected? | Shared?* | Ephemeral? | Required or Optional? | Purpose(s) |
|---|---|---|---|---|---|---|
| **Personal info** | Name | Yes | No | No | Required | App functionality, Account management |
| **Personal info** | Email address | Yes | No | No | Required | App functionality, Account management (Google Sign-In / teacher allowlist) |
| **Personal info** | User IDs | Yes | No | No | Required | App functionality, Account management (Firebase UID & parent codes) |
| **Personal info** | Phone number | Yes | No | No | Optional | App functionality (guardian contact / user-initiated SMS reminder) |
| **Personal info** | Other info *(DOB, class/grade, subjects, notes, attendance)* | Yes | No | No | Optional *(name/join date/fee required for student record)* | App functionality |
| **Financial info** | Purchase history / Payment records *(fee payments, claims, amounts, modes, receipt notes)* | Yes | No | No | Optional *(used for tuition fee tracking)* | App functionality |
| **Financial info** | Other financial info *(teacher UPI ID for payment handoff)* | Yes | No | No | Optional | App functionality |
| **Messages** | Other in-app messages *(parent–teacher chat & announcements)* | Yes | No | No | Optional | App functionality |
| **Photos and videos** | Photos *(homework images / payment proof screenshots chosen via Photo Picker)* | Yes | No | No | Optional | App functionality |
| **Files and docs** | Files and docs *(homework PDFs/Word docs & payment proof PDFs)* | Yes | No | No | Optional | App functionality |
| **App info and performance** | Crash logs / Diagnostics | No *(Crashlytics/Analytics not included)* | No | — | — | — |
| **Location / Contacts / Audio / SMS / Health / Calendar** | All others | **No** | No | — | — | — |

*\*Google Firebase / Cloud Firestore act as service providers processing data on your behalf — under Play’s Data safety rules, transfers to service providers do **not** count as “Sharing”.*

### Data Safety Notes to Double-Check
- **UPI payments:** The app opens the user’s installed UPI app (`upi://pay` intent); it never collects bank credentials, card numbers, or UPI PINs.
- **SMS reminders:** Uses `Intent.ACTION_SENDTO` (`smsto:`) which opens the user’s SMS app; the app does **not** hold `SEND_SMS` or `READ_SMS` permissions and does not collect SMS messages.
- **CSV / PDF exports:** Generated on device and handed to the Android share sheet (`ACTION_SEND`).
- **Notifications:** Uses local notifications only (no Firebase Cloud Messaging token collected).
- **Ads / Analytics:** None integrated (`No` to advertising ID and analytics).

---

## 6. Final Play Console Checklist

- [ ] App title ≤ 30 characters (`Tuition Tracker` — 15 chars, clean, no emojis/buzzwords).
- [ ] Custom adaptive launcher icon verified.
- [ ] `PRIVACY_POLICY.md` edited and hosted at a public HTTPS URL.
- [ ] Account deletion web page hosted and linked in Data safety.
- [ ] Updated `firestore.rules` deployed to production Firebase database (`ai-studio-android-tuitiont-69165754-b029-4a6e-8a8b-b05cd8cf9b68`).
- [ ] Upload key + Play App Signing SHA-1 & SHA-256 added to Firebase Console.
- [ ] Signed `.aab` tested via Internal Testing track (including R8 build, Google Sign-In, file upload/view, Hindi/Telugu switching, and account deletion).
- [ ] Content rating, Target audience, and App access (provide a test Google account / parent invite code instructions for Google Play reviewers!) completed.

# Privacy Policy — Tuition Tracker

**Effective date:** 2027-01-01  
**App package:** `com.aistudio.tuitiontracker.mkrqzp`  
**Contact / Data Fiduciary (Controller):** `[your name]`  
**Grievance Officer:** `[your name]`  
**Support email:** `[support email]`

This Privacy Policy explains how **Tuition Tracker** (“the app”, “we”, “us”) collects, uses, stores, isolates, retains, and deletes personal data when tuition owners, supporting teachers, and parents/guardians use the multi-tutor version of the app.

> **Public-Launch Blocker — Verifiable Parental Consent (VPC):**  
> The current build uses a **per-tuition 18+ / parent or legal guardian confirmation checkbox with a saved timestamp** for **testing and pilot use only**. This checkbox is **not** verifiable parental consent. **Verifiable parental consent (VPC)** — together with legal review under applicable child-privacy laws (including India’s Digital Personal Data Protection Act, 2023 and Rules) — **must be implemented before opening this app publicly to real families.**

---

## 1. Multi-Tutor Roles & Data Isolation

Tuition Tracker supports **multiple independent tuition workspaces** in one app. Each tuition’s data lives under its own isolated workspace (`/tuitions/{tuitionId}`), strictly separated by **Firebase Firestore Security Rules** so no tuition can read or modify another tuition’s data.

One verified account can hold memberships across multiple tuitions (up to 20 tuitions and 30 linked children per user account).

| Role | How Access Is Granted | What This Role Can Access & Do |
|---|---|---|
| **Owner** | Any verified user who creates a tuition after accepting the tutor responsibility confirmation. | Full management of **that tuition only**: students (add/edit/delete, up to 200 per tuition), revocable parent codes, payments, payment claims and proofs, UPI/centre settings, CSV/ZIP export & import, staff invites/removals (up to 10 staff per tuition), attendance, homework, progress, announcements, holidays, messages, and tuition deletion. |
| **Supporting Teacher (`TEACHER`)** | Invited by the tuition Owner using a **verified email address** (no teacher invite codes) and accepted by that invitee. | Can view students (read-only) and manage **attendance, entry/exit presence, homework, progress, messages, and announcements** inside that tuition only. Cannot access payments, payment claims, UPI/settings, export/import, student creation/deletion, staff invites/removals, or tuition deletion. Can leave voluntarily at any time. |
| **Parent / Guardian (`PARENT`)** | Links to a specific child using an **active, revocable 8-character parent code** issued by the tuition Owner, after completing the per-tuition 18+/guardian confirmation checkbox. | Can read **only their own linked child(ren)’s** records (profile, attendance, presence, payments, homework, progress, messages, announcements, holidays), edit their child’s guardian name and phone number, upload homework submissions, submit fee payment claims/proofs, and message the teacher(s) of that tuition. A parent may link children from **multiple tuitions** independently. |

---

## 2. Information We Collect

### Account & Authentication Data
- **Sign-in details** managed by Google Firebase Authentication:
  - **Google Sign-In** (Jetpack Credential Manager): display name, verified email address, and Firebase user ID (UID).
  - **Email & password sign-in:** email address, Firebase user ID (UID), and email verification status. Passwords are handled directly by Firebase Authentication and are never stored by the app in plaintext or Firestore.
- **Account index (`users/{uid}`):** display name, email, list of tuition IDs, and linked child references (`tuitionId`, `studentId`). This index is used only for navigation convenience and is never trusted for security authorization.
- **Staff invites & memberships:** invitee email, role (`OWNER` or `TEACHER`), status (`PENDING`, `ACCEPTED`, `REVOKED`), inviter UID, and timestamps.
- **Parent consent records (`parentAccess/{uid}`):** linked student IDs for that tuition, last used parent code, `adultConfirmed`, `consentAccepted`, consent timestamp (`consentAt`), and consent version (`consentVersion`).

### Student & Tuition Records (entered by the owner or linked parent)
- **Student details:** name, optional date of birth, joining/ending dates, class/grade, subjects, batch start time, monthly fee amount (including optional fee change history), teacher notes, and revocable 8-character parent invite code.
- **Parent / guardian contact details:** guardian name and phone number (parents may update their own contact details).
- **Attendance, Holidays & Entry/Exit:** daily present/absent records, tuition holiday dates and titles, and daily class entry/exit timestamps.
- **Progress records:** optional test titles, dates, marks scored, maximum marks, and teacher notes per student.

### Payments & Fee Claims (Owner & Linked Parent Only)
- **Fee payment records:** amount, date, payment mode (e.g., Cash, UPI, Bank), receipt number, and optional notes.
- **Payment claims submitted by parents:** claimed amount, date, optional UPI reference/note, status (`PENDING`, `CONFIRMED`, `REJECTED`), and an **optional payment proof attachment** (image or PDF).
- **Owner payment setup (optional):** UPI ID, payee name, and tuition centre name used to open UPI apps and label PDF receipts.
- **Important:** Tuition Tracker does **not** collect or store bank account numbers, card numbers, CVVs, or UPI PINs. When you tap to pay online, the app hands off the amount and payee UPI ID to your installed UPI app.

### Homework, Messages & Announcements
- **Homework:** title, file name, MIME type, file size, due date, uploader role, and uploaded file content (photos, PDFs, or documents picked through Android’s system file/photo picker).
- **Messages:** text messages exchanged between tuition staff and a student’s linked parent account, plus read-receipt timestamps.
- **Announcements:** title, message body, target audience (all students, class, or batch), and optional valid-until date.

### On-Device Preferences, Caches & Permissions
- **Local preferences:** chosen language (`en`, `hi`, `te`), active tuition ID, selected child view, notification watermarks/seen alert keys (scoped per account and tuition), and temporary parent-code list saved solely to resume an interrupted tuition deletion.
- **Temporary file cache:** downloaded homework/proof attachments and generated CSV/ZIP/PDF exports stored under the app’s private cache directory (`cacheDir/shared`).
- **Background checks:** Android WorkManager checks Firestore roughly every **60 minutes** (when connected to a network) for updates across each accessible, non-deleted tuition and linked child. Firebase Cloud Messaging (FCM) push notifications are not currently enabled.
- **Android permissions:**
  - `INTERNET` — to sync tuition records securely with Firebase.
  - `POST_NOTIFICATIONS` (optional, Android 13+) — to show local alerts for updates.
- The app does **not** request broad storage/gallery permissions, location, microphone, camera, contacts, or SMS read/send permissions. Sharing exports, receipts, or SMS reminders opens the Android system chooser or your chosen external app.

---

## 3. How We Use Information

We use collected information solely to provide Tuition Tracker’s core features:
- Authenticate owners, supporting teachers, and parents with verified emails and enforce strict per-tuition and per-child access control.
- Manage student profiles, attendance, holidays, entry/exit presence, progress/test scores, fees, receipts, homework, announcements, and parent–teacher messaging.
- Support CSV/ZIP backup export and owner-only import (students, payments, attendance).
- Display the app in English, Hindi, or Telugu.
- Detect abuse and protect the backend (via Firebase App Check and per-tuition limits).

We do **not** sell personal data, show third-party ads, include analytics/ad SDKs, or use data for advertising, profiling, or marketing.

---

## 4. Data Storage & Third-Party Service Providers

All cloud records — including uploaded homework files (`homeworkData`) and payment proof attachments (`claimProofs`) — are stored in **Google Cloud Firestore** inside the owning tuition’s isolated subcollections. Authentication is provided by **Google Firebase Authentication** and **Google Play Services / Credential Manager**. Abuse protection uses **Firebase App Check** (Play Integrity on release builds). Data is transmitted over encrypted HTTPS/TLS connections.

- Google Firebase Privacy Policy: https://firebase.google.com/support/privacy
- Google Privacy Policy: https://policies.google.com/privacy

When you export CSV/ZIP/PDF files or send an SMS reminder, those files or messages are shared directly by you through the external app you select (e.g., email, Drive, WhatsApp, or SMS) and are then governed by that app’s own privacy policy.

---

## 5. Access Control & Security

- **Verified accounts only:** Access to app data requires either Google Sign-In or a verified email/password account via Firebase Authentication.
- **Zero-trust Firestore Security Rules:** Every read and write is validated server-side against the tuition’s `members/{uid}` or `parentAccess/{uid}` records and `status` (`ACTIVE` / `DELETING` / `DELETED`).
- **Revocable parent codes:** Owners can revoke active parent codes at any time to block new links while leaving already-linked parents unaffected.
- **Integrity limits:** Per-tuition limits (200 students, 10 staff) and single-record counter rules prevent bulk tampering; server-compatible timestamp validation rejects forged future timestamps.
- **Device isolation:** Switching accounts or tuitions, signing out, deleting a tuition, or deleting an account clears in-memory state, cached attachments, exported files, active notifications, and scoped notification watermarks.
- **Firebase App Check:** Release builds integrate Google Play Integrity to help block unauthorized or non-genuine app clients.

---

## 6. Children’s Privacy & Parental Consent

Tuition Tracker is built for **adult tuition owners, supporting teachers, and parents/guardians** — not for direct sign-up by children. Student records for minors are created and maintained by the tuition owner and shared only with a parent/guardian linked via that student’s revocable invite code.

- **Current testing consent mechanism:** Before linking a child in any tuition, a parent must check the **18+ / parent or legal guardian consent box** separately for **each tuition**. The app records the confirmation flags, consent version, and timestamp in that tuition’s `parentAccess/{uid}` document.
- **Withdrawing consent:** A parent may unlink a child, delete their access inside a tuition, or delete their Tuition Tracker account at any time. Contact the tuition owner or `[support email]` to request removal of student records maintained by a tuition.
- **Blocker before public launch (REQUIRED):** A self-attested checkbox with a timestamp is **for testing and closed pilot evaluation only**. Before public launch on Google Play or onboarding the general public, **verifiable parental consent (VPC)** must be implemented and reviewed against applicable laws (e.g., India’s DPDP Act, 2023 and Rules, and any regional requirements such as COPPA/GDPR-K where offered).

---

## 7. Data Retention & Deletion

We retain account and tuition records only while the account or tuition remains active, or as needed for legitimate academic/fee record-keeping by the tuition owner.

### A. Deleting a Tuition (Owner Only)
1. Sign in as the **Owner** of the tuition and open **Team & Invites** (or tap **Resume deletion** if a previous deletion was interrupted).
2. Tap **Delete tuition**, **type the exact tuition name**, and **re-authenticate** with Google or your password.
3. The app performs deletion in safe, resumable stages:
   - Marks the tuition **`DELETING`** (blocking all new data writes while allowing cleanup).
   - Removes all tuition subcollections (attendance, presence, payments, claims, proofs, homework, homework files, chats, messages, progress, announcements, holidays, settings, invites, and parent links).
   - Deletes every student record one by one together with its parent code, plus any remaining/orphaned parent codes recorded for that tuition.
   - Removes supporting teacher memberships one by one.
   - Atomically removes the owner’s membership and marks the tuition document **`DELETED`** (a permanent tombstone so the tuition ID can **never** be reused or accessed again).
4. **Isolation:** Deleting one tuition never affects any other tuition or any other parent/teacher data in another tuition.
5. **Interrupted deletion:** If the app closes or loses connectivity mid-deletion, the tuition remains marked **`DELETING`** and displays a **Resume deletion** banner/badge so the owner can complete removal later.
6. **Device cleanup:** Local caches, exported/downloaded files, active notifications, and notification watermarks for that tuition are cleared; background checks are cancelled if no other memberships remain.

### B. Deleting Your Account
Open the navigation menu (**☰**) → **Delete account** (also available on the email verification and profile setup screens), then re-authenticate with Google or your password.

- **Parents & Supporting Teachers:** Removes only **your own** `parentAccess/{uid}` link or `members/{uid}` membership (decrementing `staffCount` atomically), deletes your `users/{uid}` profile, deletes your Firebase Authentication login, and clears all device caches, downloaded/exported files, notifications, notification stores, saved preferences, Credential Manager state, and the 60-minute background check schedule. **No tuition data and no other tuitions are deleted.**
- **Tuition Owners:** You **must delete (or finish resuming deletion of) every tuition you own first** before your account can be deleted. The app blocks owner account deletion both in the interface and before removing your profile/auth user until all owned tuitions are marked `DELETED`.
- Your underlying Google account (if used for sign-in) is **not** deleted.

### C. Email Deletion Request (If You Cannot Sign In)
If you uninstalled the app or lost access to your device, email **`[support email]`** from your registered email address with the subject **“Delete my Tuition Tracker account”** (or **“Delete my tuition data”**). We will verify account ownership and process the request within **7 business days** (note that records inside an active tuition owned by someone else may require contacting that tuition owner).

---

## 8. Changes to This Policy

We may update this Privacy Policy as features or legal requirements change. Updates will be published at this same URL with a revised effective date.

---

## 9. Contact & Grievance Officer

For privacy questions, data access/correction requests, child-data concerns, complaints, or deletion requests:

- **Contact / Grievance Officer:** `[your name]`
- **Support email:** `[support email]`
- **Address / City, State, Country:** `[optional: add postal address]`
- **App package:** `com.aistudio.tuitiontracker.mkrqzp`

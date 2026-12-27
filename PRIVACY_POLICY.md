# Privacy Policy — Tuition Tracker

**Effective date:** 2026-12-27  
**App package:** `com.aistudio.tuitiontracker.mkrqzp`  
**Contact / Data Controller:** `[Replace with your full name or tuition centre name]`  
**Support email:** `bk.chaitanya01@gmail.com` *(replace with your preferred public support email if different)*

This Privacy Policy explains how **Tuition Tracker** (“the app”, “we”, “us”) collects, uses, stores, protects, and deletes information when teachers and parents/students use the app.

---

## 1. Information We Collect

Depending on whether you use the app as a **Teacher** or a **Student / Parent**, the following data is processed:

### Account & Authentication Data
- **Sign-in details** managed by Firebase Authentication:
  - **Google Sign-In** (Jetpack Credential Manager): your display name, verified email address, and Firebase user ID (UID).
  - **Email & password sign-in:** your email address, Firebase user ID (UID), and email verification status. Passwords are handled directly by Google Firebase Authentication and are never stored by the app in plaintext or Firestore.
- **Selected role** (`TEACHER` or `PARENT`) and linked **8-character parent invite codes**.

### Student & Tuition Records (entered by the teacher or linked parent)
- **Student details:** name, optional date of birth, joining/ending dates, class/grade, subjects, batch start time, monthly fee amount (including optional fee change history), and teacher notes.
- **Parent / guardian contact details:** guardian name and phone number (parents may edit their own contact details).
- **Attendance, Holidays & Entry/Exit:** daily present/absent records, tuition holiday dates and titles, and daily class entry/exit timestamps.
- **Progress records:** optional test titles, dates, marks scored, maximum marks, and teacher notes per student.

### Payments & Fee Claims
- **Fee payment records:** amount, date, payment mode (e.g., Cash, UPI, Bank), receipt number, and optional notes.
- **Payment claims submitted by parents:** claimed amount, date, optional UPI reference/note, status (`PENDING`, `CONFIRMED`, `REJECTED`), and an **optional payment proof attachment** (image or PDF).
- **Teacher payment setup (optional):** UPI ID, payee name, and tuition centre name used to open UPI apps and label PDF receipts.
- **Important:** Tuition Tracker does **not** collect or store bank account numbers, card numbers, CVVs, or UPI PINs. When you tap to pay online, the app hands off the amount and payee UPI ID to your installed UPI app (such as Google Pay, PhonePe, or Paytm).

### Homework, Messages & Announcements
- **Homework:** title, file name, MIME type, file size, due date, uploader role, and uploaded file content (photos, PDFs, or Word documents selected by the user via Android’s system file/photo picker).
- **Messages:** text messages exchanged between a teacher and a student’s linked parent account, plus read-receipt timestamps.
- **Announcements:** title, message body, target audience (all students, class, or batch), and optional valid-until date.

### On-Device Preferences & Permissions
- **App preferences stored locally on your device:** selected language (`en`, `hi`, `te`) and currently selected child view.
- **Android permissions:**
  - `INTERNET` — to sync tuition records securely with Firebase.
  - `POST_NOTIFICATIONS` (optional, Android 13+) — to show local alerts for updates such as payments, homework, messages, and announcements.
- The app does **not** request broad storage/gallery permissions, location, microphone, camera, contacts, or SMS read/send permissions. SMS reminders and file/receipt sharing open the standard Android system chooser or your device’s SMS app.

---

## 2. How We Use Information

We use collected information solely to provide the core features of Tuition Tracker:
- Authenticate teachers and parents (via Google Sign-In or verified email/password), send email verification and password reset emails, and link parents to the correct child(ren).
- Manage student profiles, attendance, holidays, daily entry/exit status, progress/test scores, fees, receipts, homework, announcements, and parent–teacher messaging.
- Display the app in the user’s chosen language (English, Hindi, or Telugu).
- Prevent unauthorized access and enforce account/family isolation.

We do **not** sell personal data, show third-party ads, or use your data for advertising, profiling, or marketing.

---

## 3. Data Storage & Third-Party Service Providers

All cloud records (including uploaded homework files and payment proof attachments) are stored in **Google Cloud Firestore**, and authentication is handled by **Google Firebase Authentication** and **Google Play Services / Credential Manager**. Data is transmitted over encrypted HTTPS/TLS connections.

- Google Firebase Privacy Policy: https://firebase.google.com/support/privacy
- Google Privacy Policy: https://policies.google.com/privacy

If you export CSV/PDF reports or send an SMS reminder, those files/messages are shared directly by you using the external app you choose (e.g., WhatsApp, email, Google Drive, or your SMS app), which is governed by that app’s own privacy policy.

---

## 4. Access Control & Security

- Every account must authenticate with either a verified Google account or an email/password account whose email address has been verified via Firebase Authentication. Access to the app and Firestore data is blocked until email verification is complete.
- **Firestore Security Rules** strictly isolate family data: a parent can read only records belonging to student IDs linked to their account via teacher-issued 8-character codes, and cannot read other families’ data or gain teacher permissions.
- Teacher write access is restricted to the verified, allowlisted teacher email address.

---

## 5. Children’s Privacy

Tuition Tracker is designed for **teachers and parents/guardians** to manage tuition records. Student profiles and records for minors are created by the teacher and accessed by the student’s parent/guardian using an invite code issued by the teacher. We do not knowingly collect personal information directly from children without teacher/guardian involvement. If you believe a child’s information was entered inappropriately, please contact us to have it removed.

---

## 6. Data Retention & Account Deletion

We retain account and tuition records only as long as the account remains active or as needed for the tuition centre’s academic/fee record-keeping.

### How to Delete Your Account In-App
1. Sign in to **Tuition Tracker**.
2. Open the navigation menu (**☰**) and tap **Delete account** (also available on the email verification screen and the initial profile setup screen).
3. Confirm your choice and re-authenticate with **Google** (for Google accounts) or your **password** (for email/password accounts) when prompted.

**What is deleted:**
- **Parents:** your Tuition Tracker profile document (`users/{uid}`, if created), Firebase Authentication login, local child preference, and app notifications are deleted immediately. Your underlying Google account (if used) is **not** deleted. Attendance, fee, progress, and teacher records for the student are managed by the teacher; contact the teacher if you also want those student records removed.
- **Teachers:** your profile document and Firebase Authentication login are deleted immediately. You may also check the optional box in the deletion dialog to permanently erase all student, attendance, holiday, progress, fee, homework, payment claim, message, announcement, and payment setting records stored in Firestore.

### Web / Email Deletion Request
If you have uninstalled the app or cannot sign in, email **`bk.chaitanya01@gmail.com`** from your registered account email with the subject **“Delete my Tuition Tracker account”**. We will verify ownership and delete your account within **7 business days**.

---

## 7. Changes to This Policy

We may update this Privacy Policy as features change. Any updates will be posted at this same URL with a revised effective date.

---

## 8. Contact

For questions, corrections, or data deletion requests:
- **Email:** `bk.chaitanya01@gmail.com`
- **Address / Tuition Centre:** `[Optional: add city/state/country]`

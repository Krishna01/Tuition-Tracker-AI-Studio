# Multi-Tutor Clean-Start Guide

> **Do not run the wipe or deploy steps yet.** Follow this guide only after the updated multi-tutor app (Steps 3–6) is built and ready.
> **Public-launch blocker:** The 18+/guardian checkbox + timestamp is for **testing only**. Verifiable parental consent (VPC) must be implemented before launching publicly to real families.

---

## 1. Firebase Project & Database Identifiers

- **Project ID:** `gen-lang-client-0558114132` (`project_number`: `404652985021`)
- **Firestore Database ID:** `ai-studio-android-tuitiont-69165754-b029-4a6e-8a8b-b05cd8cf9b68` (never `(default)`)
- **Android package (`applicationId`):** `com.aistudio.tuitiontracker.mkrqzp`
- **Firebase BoM:** `35.1.0` (`gradle/libs.versions.toml`)
- **Config files:** `firebase.json`, `firestore.rules`, `firestore.indexes.json`

---

## 2. Export Anything You Still Want to Keep (Optional)

All existing data is test data, so no migration script is needed. If you want a copy of any test records before wiping:

1. Open the current app as teacher and use **Export & Import → Export → Select all** to save a ZIP of CSVs (including Students, Payments, Attendance, Holidays, Progress, and optionally Messages).
2. After the multi-tutor app is live, you can re-import Students, Payments, and Attendance as a fresh owner via **Export & Import → Import**.

---

## 3. Clear Legacy Root Test Data (After Updated App Is Ready)

Once the multi-tutor build is ready to install, delete the old root-level test collections from the **named** Firestore database `ai-studio-android-tuitiont-69165754-b029-4a6e-8a8b-b05cd8cf9b68` in Firebase Console → Firestore Database (select the named DB, **not** `(default)`):

- `students`
- `attendance`
- `presence`
- `payments`
- `paymentClaims`
- `claimProofs`
- `homework`
- `homeworkData`
- `chats`
- `messages`
- `progress`
- `announcements`
- `holidays`
- `settings`
- `codes`
- `users`

Alternatively, with `firebase-tools` logged in (confirm the project ID and database ID twice before running):

```bash
firebase use gen-lang-client-0558114132
firebase firestore:delete --database ai-studio-android-tuitiont-69165754-b029-4a6e-8a8b-b05cd8cf9b68 --all-collections
```

Keep Firebase Authentication users only if you want to reuse the same Google accounts; delete any unused test accounts from **Firebase Console → Authentication → Users**.

> **Note:** On each test device, clear app data (or uninstall and reinstall) after wiping Firestore so stale local caches, `NotificationWorker` watermarks, and cached files are cleared.

---

## 4. Enable Firebase App Check (Console + Step 3 SDK Wiring)

App Check enforcement lives in the Firebase Console and Android SDK — it is **not** written inside `firestore.rules`.

### A. Console Setup (can be prepared anytime)
1. Confirm your Android app `com.aistudio.tuitiontracker.mkrqzp` has **SHA-1 and SHA-256** fingerprints registered in **Firebase Console → Project settings → Your apps** (debug/upload key, plus Google Play App Signing SHA-256 once enrolled).
2. Enable the **Google Play Integrity API** in Google Cloud Console for project `gen-lang-client-0558114132`.
3. Open **Firebase Console → App Check → Apps → `com.aistudio.tuitiontracker.mkrqzp`**:
   - Register **Play Integrity** (default TTL: 1 hour).
   - Add **Debug tokens** (one per test phone/emulator) under **Manage debug tokens** once Step 3 logs the generated token from debug builds.
4. Open **Firebase Console → App Check → APIs → Cloud Firestore**:
   - Leave enforcement in **Unenforced (monitoring)** while testing Steps 3–6 so you can verify valid token metrics first.
   - Switch to **Enforce** only after confirming 100% of legitimate debug and release traffic reports verified tokens.

### B. App Code Changes (Planned in Step 3 — Not Done Yet)
- `gradle/libs.versions.toml` and `app/build.gradle.kts` currently have commented-out `firebase-appcheck-recaptcha` and `firebase-appcheck-debug`.
- In Step 3, add `firebase-appcheck-playintegrity` for release builds and enable `firebase-appcheck-debug` for debug builds (`BuildConfig.DEBUG`), initialized before Firestore calls.

---

## 5. Rules & Composite Indexes Ready for Deploy (After Updated App Is Ready)

### Composite Indexes (`firestore.indexes.json`)
All 6 existing composite indexes use `"queryScope": "COLLECTION"`, so Firestore automatically applies them to every tuition subcollection under `/tuitions/{tid}/...`:

| Collection Group | Fields | Scope |
|---|---|---|
| `messages` | `studentId` ASC, `createdAt` DESC | `COLLECTION` |
| `homework` | `studentId` ASC, `date` DESC | `COLLECTION` |
| `paymentClaims` | `studentId` ASC, `date` DESC | `COLLECTION` |
| `payments` | `studentId` ASC, `date` ASC | `COLLECTION` |
| `attendance` | `studentId` ASC, `date` ASC | `COLLECTION` |
| `progress` | `studentId` ASC, `createdAt` ASC | `COLLECTION` |

No `COLLECTION_GROUP` indexes are needed because the app looks up each user's tuitions from `/users/{uid}` (`tuitionIds` ≤ 20, `childLinks` ≤ 30) and fetches exact documents by path instead of running cross-tuition collection-group queries.

### Deploy Command (Run Only in Step 7)
`firebase.json` already targets the single named database `ai-studio-android-tuitiont-69165754-b029-4a6e-8a8b-b05cd8cf9b68` with `firestore.rules` and `firestore.indexes.json`.

When the updated app is ready and verified:

```bash
# 1. Confirm rules tests still pass
firebase emulators:exec --only firestore --project demo-no-project 'node --test firestore.test.js'

# 2. Deploy rules + indexes together (Step 7)
firebase deploy --only firestore:rules,firestore:indexes --project gen-lang-client-0558114132
```

---

## 6. Onboard `bk.chaitanya01@gmail.com` as a Normal Owner

The new `firestore.rules` removes the old hardcoded teacher email check (`isAllowedTeacherEmail`). Your account joins like any other tutor:

1. Install the updated multi-tutor app (Steps 3–6) and sign in with Google using **`bk.chaitanya01@gmail.com`** (verified email).
2. Complete **Create Tuition** to create `/tuitions/{tid}` and `/tuitions/{tid}/members/{uid}` (`role: "OWNER"`, `maxStudents: 200`, `maxStaff: 10`, `studentCount: 0`, `staffCount: 1`) atomically.
3. Configure **Settings** (tuition name, UPI ID, payee name) — owner-only.
4. *(Optional)* Invite supporting teachers by verified email (no teacher codes) via **Team & Invites**.
5. Add or import students (new 8-char revocable parent codes are generated automatically).
6. Smoke-test with a second Google account (supporting teacher invite, parent code link with 18+/guardian consent checkbox + timestamp, and verify a second tuition cannot see the first).

---

## 7. Quick Pre-Deploy & Rollback Checklist

- [ ] Updated multi-tutor app builds cleanly and all unit tests pass.
- [ ] `firestore.test.js` passes 100% against the Firestore emulator.
- [ ] Optional CSV/ZIP backup exported if you want any test data saved.
- [ ] Legacy root collections cleared on `ai-studio-android-tuitiont-69165754-b029-4a6e-8a8b-b05cd8cf9b68`.
- [ ] App Check registered (Play Integrity + debug token) and initially set to **Monitor** mode.
- [ ] Rules and indexes deployed together in Step 7 (never deploy before the updated app is ready).
- [ ] `bk.chaitanya01@gmail.com` onboarded via **Create Tuition** and verified.
- [ ] **Before public launch:** replace the testing-only consent checkbox with **verifiable parental consent (VPC)** and publish the updated `PRIVACY_POLICY.md`.

**Rollback note:** Because existing data is test data and there are no legacy rules in `firestore.rules`, keep the previous APK and previous rules commit (if stored in Git) until Step 7 verification passes, or switch the app back to test mode before wiping.

---

## 8. Updated Rules Behavior for Import & Deletion (Step 1 Hardening)

- **Tuition IDs are permanently non-reusable (`DELETED` tombstone):**
  - `/tuitions/{tid}` has `allow delete: if false`.
  - After all students (`studentCount == 0`) and supporting teachers (`staffCount == 1`) plus subcollection data are removed while `status == 'DELETING'`, a final atomic batch deletes `members/{ownerUid}` and marks `/tuitions/{tid}` as `status: 'DELETED'`, `staffCount: 0`, `deletedAt`, `lastStaffOp: 'DELETE_TUITION'`, `lastStaffUid: ownerUid`.
  - Once `status == 'DELETED'`, all reads and writes to `/tuitions/{tid}`, its subcollections, and its `/codes/{code}` entries are permanently denied, and the tuition ID can never be recreated.
- **CSV Import (Step 3–4 plan update):**
  - **Students** must be imported **one atomic batch per student** (student doc + parent code + `tuitions/{tid}` update with `studentCount + 1`, `lastStudentOp: 'CREATE'`, `lastStudentId: sid`), with a clear progress indicator and cancel support.
  - **Payments** and **Attendance** do not affect `studentCount`, so they continue saving in multi-row safe batches.
- **Deletion & Staff Removal (Step 4 & Step 6 plan update):**
  - Deleting a student runs **one atomic batch per student** (student doc + code + `studentCount - 1`, `lastStudentOp: 'DELETE'`, `lastStudentId: sid`), after/alongside cleaning that student's records.
  - Removing or leaving as a supporting teacher runs **one atomic batch per teacher** (member doc + `staffCount - 1`, `lastStaffOp: 'REMOVE'`, `lastStaffUid: uid`).
  - Finalizing tuition deletion runs only after `studentCount == 0` and `staffCount == 1`, marking `DELETED` instead of deleting `/tuitions/{tid}`.

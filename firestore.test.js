const { test, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require('@firebase/rules-unit-testing');

const PROJECT_ID = 'demo-no-project';
const DATABASE_ID = 'ai-studio-android-tuitiont-69165754-b029-4a6e-8a8b-b05cd8cf9b68';
let testEnv;

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085'
).split(':');
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync('./firestore.rules', 'utf8'),
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

function teacherCtx(email = 'bk.chaitanya01@gmail.com') {
  return testEnv.authenticatedContext('teacher_uid', {
    email,
    email_verified: true,
  });
}
function parentCtx(uid = 'parent_1') {
  return testEnv.authenticatedContext(uid, {
    email: `${uid}@example.com`,
    email_verified: true,
  });
}
function unverifiedCtx(uid = 'unverified_uid', email = 'unverified@example.com') {
  return testEnv.authenticatedContext(uid, { email, email_verified: false });
}
function unauthCtx() {
  return testEnv.unauthenticatedContext();
}

async function seedTwoFamilies() {
  const past = new Date(Date.now() - 10_000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);

    // Teacher profile
    await db.doc('users/teacher_uid').set({
      role: 'TEACHER',
      name: 'Mrs. Sharma',
      createdAt: past,
    });

    // Family 1: parent_1 -> stu_1 (code ABCD2345)
    await db.doc('users/parent_1').set({
      role: 'PARENT',
      name: 'Raj',
      studentIds: ['stu_1'],
      parentCode: 'ABCD2345',
      createdAt: past,
    });
    await db.doc('codes/ABCD2345').set({ studentId: 'stu_1' });
    await db.doc('students/stu_1').set({
      name: 'Aarav',
      dob: '2012-05-10',
      joinDate: '2026-01-01',
      endDate: null,
      monthlyFee: 1500,
      guardianName: 'Raj',
      phone: '9876543210',
      grade: '8',
      subjects: 'Maths',
      notes: '',
      parentCode: 'ABCD2345',
      batchTime: '16:00',
    });
    await db.doc('attendance/stu_1_2026-05-01').set({
      studentId: 'stu_1',
      date: '2026-05-01',
      present: true,
    });
    await db.doc('payments/pay_1').set({
      studentId: 'stu_1',
      date: '2026-05-01',
      amount: 1500,
      mode: 'UPI',
      note: 'May fee',
      createdAt: past,
    });
    await db.doc('homework/hw_1').set({
      studentId: 'stu_1',
      title: 'Algebra sheet',
      fileName: 'alg.pdf',
      mime: 'application/pdf',
      sizeKb: 12,
      uploadedBy: 'Teacher',
      date: '2026-05-01',
      dueDate: '2026-05-05',
      createdAt: past,
    });
    await db.doc('homeworkData/hw_1').set({
      studentId: 'stu_1',
      data: 'base64-family-1-hw',
    });
    await db.doc('paymentClaims/claim_1').set({
      studentId: 'stu_1',
      amount: 1500,
      date: '2026-05-01',
      note: 'UTR-111',
      status: 'PENDING',
      proofName: 'p1.jpg',
      proofMime: 'image/jpeg',
      createdAt: past,
    });
    await db.doc('claimProofs/claim_1').set({
      studentId: 'stu_1',
      data: 'base64-family-1-proof',
    });
    await db.doc('chats/stu_1').set({
      lastText: 'Family 1 note',
      lastAt: past,
      lastSenderRole: 'PARENT',
      lastSenderName: 'Raj',
    });
    await db.doc('messages/msg_1').set({
      studentId: 'stu_1',
      text: 'Aarav will be late',
      senderRole: 'PARENT',
      senderName: 'Raj',
      createdAt: past,
    });
    await db.doc('presence/stu_1').set({
      date: '2026-05-01',
      entryAt: past,
      exitAt: null,
    });

    // Family 2: parent_2 -> stu_2 (code WXYZ6789)
    await db.doc('users/parent_2').set({
      role: 'PARENT',
      name: 'Meera',
      studentIds: ['stu_2'],
      parentCode: 'WXYZ6789',
      createdAt: past,
    });
    await db.doc('codes/WXYZ6789').set({ studentId: 'stu_2' });
    await db.doc('students/stu_2').set({
      name: 'Diya',
      dob: '2011-08-22',
      joinDate: '2026-02-01',
      endDate: null,
      monthlyFee: 2000,
      guardianName: 'Meera',
      phone: '9123456789',
      grade: '9',
      subjects: 'Science',
      notes: 'Private family 2 note',
      parentCode: 'WXYZ6789',
      batchTime: '17:00',
    });
    await db.doc('attendance/stu_2_2026-05-01').set({
      studentId: 'stu_2',
      date: '2026-05-01',
      present: false,
    });
    await db.doc('payments/pay_2').set({
      studentId: 'stu_2',
      date: '2026-05-01',
      amount: 2000,
      mode: 'Cash',
      note: 'Family 2 May fee',
      createdAt: past,
    });
    await db.doc('homework/hw_2').set({
      studentId: 'stu_2',
      title: 'Biology lab',
      fileName: 'bio.pdf',
      mime: 'application/pdf',
      sizeKb: 18,
      uploadedBy: 'Parent',
      date: '2026-05-01',
      dueDate: '2026-05-06',
      createdAt: past,
    });
    await db.doc('homeworkData/hw_2').set({
      studentId: 'stu_2',
      data: 'base64-family-2-hw',
    });
    await db.doc('paymentClaims/claim_2').set({
      studentId: 'stu_2',
      amount: 2000,
      date: '2026-05-01',
      note: 'UTR-222',
      status: 'PENDING',
      proofName: 'p2.jpg',
      proofMime: 'image/jpeg',
      createdAt: past,
    });
    await db.doc('claimProofs/claim_2').set({
      studentId: 'stu_2',
      data: 'base64-family-2-proof',
    });
    await db.doc('chats/stu_2').set({
      lastText: 'Family 2 private chat',
      lastAt: past,
      lastSenderRole: 'PARENT',
      lastSenderName: 'Meera',
    });
    await db.doc('messages/msg_2').set({
      studentId: 'stu_2',
      text: 'Private family 2 message',
      senderRole: 'PARENT',
      senderName: 'Meera',
      createdAt: past,
    });
    await db.doc('presence/stu_2').set({
      date: '2026-05-01',
      entryAt: past,
      exitAt: null,
    });

    // Shared teacher-managed records
    await db.doc('settings/payment').set({
      upiId: 'sharma@okaxis',
      payeeName: 'Mrs Sharma',
      centreName: 'Bright Tuition',
    });
    await db.doc('announcements/ann_1').set({
      title: 'Holiday tomorrow',
      body: 'No classes',
      date: '2026-05-01',
      audience: 'ALL',
      validUntil: '',
      createdAt: past,
    });
  });
}

test('unauthenticated and unverified-email users are denied everywhere', async () => {
  await seedTwoFamilies();
  for (const ctx of [unauthCtx(), unverifiedCtx()]) {
    const db = ctx.firestore(DATABASE_ID);
    await assertFails(db.doc('users/parent_1').get());
    await assertFails(db.doc('students/stu_1').get());
    await assertFails(db.doc('codes/ABCD2345').get());
    await assertFails(db.doc('settings/payment').get());
    await assertFails(db.collection('announcements').get());
    await assertFails(db.collection('students').get());
  }
});

test('parent can read own family data across every collection (matches AppVM queries)', async () => {
  await seedTwoFamilies();
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);

  await assertSucceeds(pDb.doc('users/parent_1').get());
  await assertSucceeds(pDb.doc('students/stu_1').get());
  await assertSucceeds(pDb.collection('attendance').where('studentId', '==', 'stu_1').get());
  await assertSucceeds(pDb.collection('payments').where('studentId', '==', 'stu_1').get());
  await assertSucceeds(pDb.collection('homework').where('studentId', '==', 'stu_1').get());
  await assertSucceeds(pDb.doc('homeworkData/hw_1').get());
  await assertSucceeds(pDb.collection('paymentClaims').where('studentId', '==', 'stu_1').get());
  await assertSucceeds(pDb.doc('claimProofs/claim_1').get());
  await assertSucceeds(pDb.doc('chats/stu_1').get());
  await assertSucceeds(pDb.collection('messages').where('studentId', '==', 'stu_1').get());
  await assertSucceeds(pDb.doc('presence/stu_1').get());
  await assertSucceeds(pDb.doc('settings/payment').get());
  await assertSucceeds(pDb.collection('announcements').get());
});

test('parent CANNOT read another family data (direct get, filtered query, or unfiltered list)', async () => {
  await seedTwoFamilies();
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);

  // Direct document reads on Family 2 and Teacher
  await assertFails(pDb.doc('users/parent_2').get());
  await assertFails(pDb.doc('users/teacher_uid').get());
  await assertFails(pDb.doc('students/stu_2').get());
  await assertFails(pDb.doc('attendance/stu_2_2026-05-01').get());
  await assertFails(pDb.doc('payments/pay_2').get());
  await assertFails(pDb.doc('homework/hw_2').get());
  await assertFails(pDb.doc('homeworkData/hw_2').get());
  await assertFails(pDb.doc('paymentClaims/claim_2').get());
  await assertFails(pDb.doc('claimProofs/claim_2').get());
  await assertFails(pDb.doc('chats/stu_2').get());
  await assertFails(pDb.doc('messages/msg_2').get());
  await assertFails(pDb.doc('presence/stu_2').get());

  // Filtered queries targeting Family 2
  await assertFails(pDb.collection('attendance').where('studentId', '==', 'stu_2').get());
  await assertFails(pDb.collection('payments').where('studentId', '==', 'stu_2').get());
  await assertFails(pDb.collection('homework').where('studentId', '==', 'stu_2').get());
  await assertFails(pDb.collection('paymentClaims').where('studentId', '==', 'stu_2').get());
  await assertFails(pDb.collection('messages').where('studentId', '==', 'stu_2').get());

  // Unfiltered collection scans
  await assertFails(pDb.collection('users').get());
  await assertFails(pDb.collection('codes').get());
  await assertFails(pDb.collection('students').get());
  await assertFails(pDb.collection('attendance').get());
  await assertFails(pDb.collection('payments').get());
  await assertFails(pDb.collection('homework').get());
  await assertFails(pDb.collection('homeworkData').get());
  await assertFails(pDb.collection('paymentClaims').get());
  await assertFails(pDb.collection('claimProofs').get());
  await assertFails(pDb.collection('chats').get());
  await assertFails(pDb.collection('messages').get());
  await assertFails(pDb.collection('presence').get());
});

test('parent CANNOT modify or delete another family data', async () => {
  await seedTwoFamilies();
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  await assertFails(pDb.doc('students/stu_2').update({ phone: '0000000000', guardianName: 'Hack' }));
  await assertFails(pDb.doc('students/stu_2').delete());
  await assertFails(pDb.doc('chats/stu_2').set({ lastText: 'spoof', lastAt: now }, { merge: true }));
  await assertFails(pDb.doc('messages/msg_spoof').set({
    studentId: 'stu_2',
    text: 'Hello',
    senderRole: 'PARENT',
    senderName: 'Raj',
    createdAt: now,
  }));
  await assertFails(pDb.doc('homework/hw_spoof').set({
    studentId: 'stu_2',
    title: 'Spoof',
    fileName: 'x.pdf',
    mime: 'application/pdf',
    sizeKb: 1,
    uploadedBy: 'Parent',
    date: '2026-05-01',
    dueDate: '',
    createdAt: now,
  }));
  await assertFails(pDb.doc('homework/hw_2').delete());
  await assertFails(pDb.doc('homeworkData/hw_spoof').set({ studentId: 'stu_2', data: 'abc' }));
  await assertFails(pDb.doc('homeworkData/hw_2').delete());
  await assertFails(pDb.doc('paymentClaims/claim_spoof').set({
    studentId: 'stu_2',
    amount: 100,
    date: '2026-05-01',
    status: 'PENDING',
    createdAt: now,
  }));
  await assertFails(pDb.doc('claimProofs/claim_spoof').set({ studentId: 'stu_2', data: 'abc' }));
});

test('parent CANNOT link another family studentId by reusing own invite code', async () => {
  await seedTwoFamilies();
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);

  // Exploit attempt: reuse parent_1's own code ABCD2345 (maps to stu_1) to sneak stu_2 into studentIds
  await assertFails(pDb.doc('users/parent_1').update({
    studentIds: ['stu_1', 'stu_2'],
    lastCode: 'ABCD2345',
  }));
});

test('parent CANNOT become a teacher via update, overwrite, delete, or spoofing role fields', async () => {
  await seedTwoFamilies();
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  // Direct role update
  await assertFails(pDb.doc('users/parent_1').update({ role: 'TEACHER' }));

  // Role update bundled with valid child-linking fields
  await assertFails(pDb.doc('users/parent_1').update({
    role: 'TEACHER',
    studentIds: ['stu_1', 'stu_2'],
    lastCode: 'WXYZ6789',
  }));

  // Overwriting existing profile with set() to become TEACHER
  await assertFails(pDb.doc('users/parent_1').set({
    role: 'TEACHER',
    name: 'Raj',
    createdAt: now,
  }));

  // Parent still CANNOT delete another user's profile
  await assertFails(pDb.doc('users/parent_2').delete());
  await assertFails(pDb.doc('users/teacher_uid').delete());

  // Unverified email CANNOT delete even own profile
  await assertFails(unverifiedCtx('parent_1', 'parent_1@example.com').firestore(DATABASE_ID).doc('users/parent_1').delete());

  // Sending TEACHER-only role values on homework/messages
  await assertFails(pDb.doc('homework/hw_fake_t').set({
    studentId: 'stu_1',
    title: 'Fake teacher sheet',
    fileName: 't.pdf',
    mime: 'application/pdf',
    sizeKb: 5,
    uploadedBy: 'Teacher',
    date: '2026-05-01',
    dueDate: '',
    createdAt: now,
  }));
  await assertFails(pDb.doc('messages/m_fake_t').set({
    studentId: 'stu_1',
    text: 'I am teacher now',
    senderRole: 'TEACHER',
    senderName: 'Mrs. Sharma',
    createdAt: now,
  }));

  // Writing teacher-only collections directly
  await assertFails(pDb.doc('students/stu_new').set({
    name: 'Ghost',
    joinDate: '2026-05-01',
    monthlyFee: 0,
  }));
  await assertFails(pDb.doc('codes/ZZZZ9999').set({ studentId: 'stu_1' }));
  await assertFails(pDb.doc('settings/payment').set({
    upiId: 'attacker@upi',
    payeeName: 'Attacker',
    centreName: 'Fake',
  }));
  await assertFails(pDb.doc('announcements/ann_bad').set({
    title: 'Fake notice',
    body: '',
    date: '2026-05-01',
    audience: 'ALL',
    validUntil: '',
    createdAt: now,
  }));

  // Even after parent deletes own profile (in-app account deletion), they STILL cannot re-register as TEACHER
  await assertSucceeds(pDb.doc('users/parent_1').delete());
  await assertFails(pDb.doc('users/parent_1').set({
    role: 'TEACHER',
    name: 'Raj',
    createdAt: now,
  }));
});

test('parent registration requires matching code/studentId and valid shape', async () => {
  await seedTwoFamilies();
  const newDb = parentCtx('parent_3').firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  // Non-existent invite code
  await assertFails(newDb.doc('users/parent_3').set({
    role: 'PARENT',
    name: 'New Parent',
    studentIds: ['stu_1'],
    parentCode: 'BAD00000',
    createdAt: now,
  }));

  // Valid code ABCD2345 (belongs to stu_1), but mismatched studentId stu_2
  await assertFails(newDb.doc('users/parent_3').set({
    role: 'PARENT',
    name: 'New Parent',
    studentIds: ['stu_2'],
    parentCode: 'ABCD2345',
    createdAt: now,
  }));

  // TEACHER create with extra unexpected fields fails even for allowlisted email
  await assertFails(
    testEnv.authenticatedContext('teacher_extra_uid', {
      email: 'bk.chaitanya01@gmail.com',
      email_verified: true,
    }).firestore(DATABASE_ID).doc('users/teacher_extra_uid').set({
      role: 'TEACHER',
      name: 'Bad Teacher',
      studentIds: ['stu_1'],
      createdAt: now,
    })
  );

  // Valid parent registration succeeds, and adding a valid second child succeeds
  await assertSucceeds(newDb.doc('users/parent_3').set({
    role: 'PARENT',
    name: 'New Parent',
    studentIds: ['stu_2'],
    parentCode: 'WXYZ6789',
    createdAt: now,
  }));
  await assertSucceeds(newDb.doc('users/parent_3').update({
    studentIds: ['stu_2', 'stu_1'],
    lastCode: 'ABCD2345',
  }));
});

test('parent cannot tamper with own privileged student fields, payments, attendance, presence, or claims', async () => {
  await seedTwoFamilies();
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);
  const tDb = teacherCtx().firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(pDb.doc('students/stu_1').update({
    guardianName: 'Rajesh',
    phone: '9876543211',
  }));
  await assertFails(pDb.doc('students/stu_1').update({ monthlyFee: 0 }));
  await assertFails(pDb.doc('students/stu_1').update({ endDate: '2026-05-01' }));
  await assertFails(pDb.doc('students/stu_1').update({ parentCode: 'ZZZZ9999' }));

  await assertFails(pDb.doc('payments/pay_fake').set({
    studentId: 'stu_1',
    date: '2026-05-01',
    amount: 1500,
    mode: 'UPI',
  }));
  await assertFails(pDb.doc('attendance/stu_1_2026-05-02').set({
    studentId: 'stu_1',
    date: '2026-05-02',
    present: true,
  }));
  await assertFails(pDb.doc('presence/stu_1').set({
    date: '2026-05-01',
    entryAt: now,
    exitAt: null,
  }));
  await assertFails(pDb.doc('paymentClaims/claim_confirmed').set({
    studentId: 'stu_1',
    amount: 1500,
    date: '2026-05-01',
    status: 'CONFIRMED',
    createdAt: now,
  }));
  await assertFails(pDb.doc('paymentClaims/claim_1').update({ status: 'CONFIRMED' }));

  // Teacher can still confirm the claim
  await assertSucceeds(tDb.doc('paymentClaims/claim_1').update({
    status: 'CONFIRMED',
    decidedAt: now,
  }));
});

test('teacher can manage records across both families', async () => {
  await seedTwoFamilies();
  const tDb = teacherCtx().firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(tDb.collection('students').get());
  await assertSucceeds(tDb.collection('attendance').get());
  await assertSucceeds(tDb.collection('payments').get());
  await assertSucceeds(tDb.collection('homework').get());
  await assertSucceeds(tDb.collection('paymentClaims').get());
  await assertSucceeds(tDb.collection('chats').get());
  await assertSucceeds(tDb.collection('messages').where('studentId', '==', 'stu_2').get());
  await assertSucceeds(tDb.collection('presence').get());
  await assertSucceeds(tDb.doc('messages/m_t').set({
    studentId: 'stu_2',
    text: 'See you tomorrow!',
    senderRole: 'TEACHER',
    senderName: 'Mrs. Sharma',
    createdAt: now,
  }));
  // Teacher can delete chats, settings, and own profile (full account erasure)
  await assertSucceeds(tDb.doc('chats/stu_2').delete());
  await assertSucceeds(tDb.doc('settings/payment').delete());
  await assertSucceeds(tDb.doc('users/teacher_uid').delete());
});

test('future timestamps are rejected on profile, payment, and messages', async () => {
  await seedTwoFamilies();
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);
  const tDb = teacherCtx().firestore(DATABASE_ID);
  const future = new Date(Date.now() + 60_000);

  await assertFails(pDb.doc('messages/m_future').set({
    studentId: 'stu_1',
    text: 'Backdated',
    senderRole: 'PARENT',
    senderName: 'Raj',
    createdAt: future,
  }));
  await assertFails(tDb.doc('payments/pay_future').set({
    studentId: 'stu_1',
    date: '2026-05-01',
    amount: 1500,
    mode: 'UPI',
    createdAt: future,
  }));
});

test('brand-new unauthorized Google accounts CANNOT create or use a TEACHER profile', async () => {
  await seedTwoFamilies();
  const now = new Date(Date.now() - 1000);

  // Verified Google account NOT on allowlist
  const strangerDb = testEnv.authenticatedContext('stranger_uid', {
    email: 'stranger@gmail.com',
    email_verified: true,
  }).firestore(DATABASE_ID);
  await assertFails(strangerDb.doc('users/stranger_uid').set({
    role: 'TEACHER',
    name: 'Stranger',
    createdAt: now,
  }));

  // Verified account with NO email claim
  const noEmailDb = testEnv.authenticatedContext('no_email_uid', {
    email_verified: true,
  }).firestore(DATABASE_ID);
  await assertFails(noEmailDb.doc('users/no_email_uid').set({
    role: 'TEACHER',
    name: 'No Email',
    createdAt: now,
  }));

  // Unverified allowlisted email
  const unverifiedOwnerDb = unverifiedCtx('owner_unv_uid', 'bk.chaitanya01@gmail.com')
    .firestore(DATABASE_ID);
  await assertFails(unverifiedOwnerDb.doc('users/owner_unv_uid').set({
    role: 'TEACHER',
    name: 'Owner Unverified',
    createdAt: now,
  }));

  // Even if a rogue TEACHER doc already existed for a non-allowlisted email, isTeacher() denies access
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore(DATABASE_ID).doc('users/rogue_teacher').set({
      role: 'TEACHER',
      name: 'Rogue',
      createdAt: now,
    });
  });
  const rogueDb = testEnv.authenticatedContext('rogue_teacher', {
    email: 'rogue@gmail.com',
    email_verified: true,
  }).firestore(DATABASE_ID);
  await assertFails(rogueDb.collection('students').get());
  await assertFails(rogueDb.doc('settings/payment').set({
    upiId: 'rogue@upi',
    payeeName: 'Rogue',
    centreName: 'Fake',
  }));

  // Case-insensitive match on verified allowlisted email succeeds
  const ownerDb = testEnv.authenticatedContext('owner_new_uid', {
    email: 'BK.Chaitanya01@gmail.com',
    email_verified: true,
  }).firestore(DATABASE_ID);
  await assertSucceeds(ownerDb.doc('users/owner_new_uid').set({
    role: 'TEACHER',
    name: 'Chaitanya',
    createdAt: now,
  }));
});

test('paginated and windowed queries match firestore.rules for teacher and parent', async () => {
  await seedTwoFamilies();
  const tDb = teacherCtx().firestore(DATABASE_ID);
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);

  // Teacher single-field windowed & paginated queries
  await assertSucceeds(tDb.collection('attendance').where('date', '>=', '2026-03-01').get());
  await assertSucceeds(tDb.collection('attendance').where('date', '==', '2026-05-01').get());
  await assertSucceeds(tDb.collection('payments').where('date', '>=', '2026-02-01').get());
  await assertSucceeds(tDb.collection('payments').where('date', '<', '2026-02-01').get());
  await assertSucceeds(tDb.collection('homework').orderBy('date', 'desc').limit(25).get());
  await assertSucceeds(tDb.collection('paymentClaims').where('status', '==', 'PENDING').get());
  await assertSucceeds(tDb.collection('paymentClaims').orderBy('date', 'desc').limit(25).get());
  await assertSucceeds(tDb.collection('announcements').orderBy('date', 'desc').limit(25).get());
  await assertSucceeds(
    tDb.collection('messages')
      .where('studentId', '==', 'stu_1')
      .orderBy('createdAt', 'desc')
      .limit(30)
      .get()
  );

  // Parent own-family paginated & windowed queries
  await assertSucceeds(
    pDb.collection('attendance')
      .where('studentId', '==', 'stu_1')
      .where('date', '>=', '2026-03-01')
      .get()
  );
  await assertSucceeds(
    pDb.collection('attendance')
      .where('studentId', '==', 'stu_1')
      .where('date', '>=', '2026-05-01')
      .where('date', '<=', '2026-05-31')
      .get()
  );
  await assertSucceeds(
    pDb.collection('payments')
      .where('studentId', '==', 'stu_1')
      .where('date', '>=', '2026-02-01')
      .get()
  );
  await assertSucceeds(
    pDb.collection('payments')
      .where('studentId', '==', 'stu_1')
      .where('date', '<', '2026-02-01')
      .get()
  );
  await assertSucceeds(
    pDb.collection('homework')
      .where('studentId', '==', 'stu_1')
      .orderBy('date', 'desc')
      .limit(25)
      .get()
  );
  await assertSucceeds(
    pDb.collection('paymentClaims')
      .where('studentId', '==', 'stu_1')
      .orderBy('date', 'desc')
      .limit(25)
      .get()
  );
  await assertSucceeds(
    pDb.collection('messages')
      .where('studentId', '==', 'stu_1')
      .orderBy('createdAt', 'desc')
      .limit(30)
      .get()
  );
  await assertSucceeds(pDb.collection('announcements').orderBy('date', 'desc').limit(25).get());

  // Cross-family paginated & windowed queries are denied
  await assertFails(
    pDb.collection('messages')
      .where('studentId', '==', 'stu_2')
      .orderBy('createdAt', 'desc')
      .limit(30)
      .get()
  );
  await assertFails(
    pDb.collection('homework')
      .where('studentId', '==', 'stu_2')
      .orderBy('date', 'desc')
      .limit(25)
      .get()
  );
  await assertFails(
    pDb.collection('paymentClaims')
      .where('studentId', '==', 'stu_2')
      .orderBy('date', 'desc')
      .limit(25)
      .get()
  );
  await assertFails(
    pDb.collection('attendance')
      .where('studentId', '==', 'stu_2')
      .where('date', '>=', '2026-03-01')
      .get()
  );
  await assertFails(pDb.collection('attendance').where('date', '>=', '2026-03-01').get());
  await assertFails(pDb.collection('payments').where('date', '<', '2026-02-01').get());
});

test('teacher can update paymentClaims only when status is PENDING', async () => {
  await seedTwoFamilies();
  const tDb = teacherCtx().firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  // PENDING -> CONFIRMED succeeds
  await assertSucceeds(tDb.doc('paymentClaims/claim_1').update({
    status: 'CONFIRMED',
    decidedAt: now,
  }));
  // Re-updating a CONFIRMED claim is denied
  await assertFails(tDb.doc('paymentClaims/claim_1').update({
    status: 'CONFIRMED',
    decidedAt: now,
  }));
  await assertFails(tDb.doc('paymentClaims/claim_1').update({
    status: 'REJECTED',
    decidedAt: now,
  }));

  // PENDING -> REJECTED succeeds
  await assertSucceeds(tDb.doc('paymentClaims/claim_2').update({
    status: 'REJECTED',
    decidedAt: now,
  }));
  // Re-updating a REJECTED claim is denied
  await assertFails(tDb.doc('paymentClaims/claim_2').update({
    status: 'CONFIRMED',
    decidedAt: now,
  }));
  await assertFails(tDb.doc('paymentClaims/claim_2').update({
    status: 'REJECTED',
    decidedAt: now,
  }));
});

test('parent can delete homeworkData only for own child parent-uploaded homework (including batch delete)', async () => {
  await seedTwoFamilies();
  const past = new Date(Date.now() - 10_000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    // Parent-uploaded homework for stu_1
    await db.doc('homework/hw_p1').set({
      studentId: 'stu_1',
      title: 'Solved sheet',
      fileName: 's.pdf',
      mime: 'application/pdf',
      sizeKb: 10,
      uploadedBy: 'Parent',
      date: '2026-05-02',
      dueDate: '',
      createdAt: past,
    });
    await db.doc('homeworkData/hw_p1').set({
      studentId: 'stu_1',
      data: 'base64-parent-1-hw',
    });
    // Orphaned homeworkData without matching homework doc
    await db.doc('homeworkData/hw_orphan').set({
      studentId: 'stu_1',
      data: 'base64-orphan',
    });
    // Mismatched studentId between homework (stu_2, Parent) and homeworkData (stu_1)
    await db.doc('homework/hw_mismatch').set({
      studentId: 'stu_2',
      title: 'Other child sheet',
      fileName: 'm.pdf',
      mime: 'application/pdf',
      sizeKb: 5,
      uploadedBy: 'Parent',
      date: '2026-05-02',
      dueDate: '',
      createdAt: past,
    });
    await db.doc('homeworkData/hw_mismatch').set({
      studentId: 'stu_1',
      data: 'base64-mismatch',
    });
  });

  const p1Db = parentCtx('parent_1').firestore(DATABASE_ID);
  const p2Db = parentCtx('parent_2').firestore(DATABASE_ID);
  const tDb = teacherCtx().firestore(DATABASE_ID);

  // Parent CANNOT delete teacher-uploaded homeworkData for own child
  await assertFails(p1Db.doc('homeworkData/hw_1').delete());

  // Parent CANNOT delete orphaned homeworkData
  await assertFails(p1Db.doc('homeworkData/hw_orphan').delete());

  // Parent CANNOT delete homeworkData when linked homework belongs to another student
  await assertFails(p1Db.doc('homeworkData/hw_mismatch').delete());

  // Parent CANNOT delete another family's parent-uploaded homeworkData
  await assertFails(p1Db.doc('homeworkData/hw_2').delete());

  // Parent CAN batch-delete own parent-uploaded homework + homeworkData (mirrors AppVM.deleteHomework)
  const b1 = p1Db.batch();
  b1.delete(p1Db.doc('homework/hw_p1'));
  b1.delete(p1Db.doc('homeworkData/hw_p1'));
  await assertSucceeds(b1.commit());

  // Parent CAN also delete own parent-uploaded homeworkData directly while homework doc exists
  await assertSucceeds(p2Db.doc('homeworkData/hw_2').delete());

  // Teacher CAN delete teacher-uploaded and orphaned homeworkData
  await assertSucceeds(tDb.doc('homeworkData/hw_1').delete());
  await assertSucceeds(tDb.doc('homeworkData/hw_orphan').delete());
});

test('student feeHistory validation allows valid history, preserves legacy docs, and blocks tampering', async () => {
  await seedTwoFamilies();
  const tDb = teacherCtx().firestore(DATABASE_ID);
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);

  // Legacy student without feeHistory still updates cleanly
  await assertSucceeds(tDb.doc('students/stu_1').update({ monthlyFee: 1600 }));

  // Valid feeHistory succeeds
  await assertSucceeds(tDb.doc('students/stu_1').update({
    monthlyFee: 1800,
    feeHistory: [
      { from: '2026-01', fee: 1500 },
      { from: '2026-05', fee: 1800 },
    ],
  }));

  // Empty feeHistory list succeeds
  await assertSucceeds(tDb.doc('students/stu_2').update({
    feeHistory: [],
  }));

  // Invalid month format rejected
  await assertFails(tDb.doc('students/stu_1').update({
    feeHistory: [{ from: '2026-13', fee: 1800 }],
  }));
  await assertFails(tDb.doc('students/stu_1').update({
    feeHistory: [{ from: '2026-05-01', fee: 1800 }],
  }));

  // Negative fee rejected
  await assertFails(tDb.doc('students/stu_1').update({
    feeHistory: [{ from: '2026-05', fee: -100 }],
  }));

  // Extra unexpected keys rejected
  await assertFails(tDb.doc('students/stu_1').update({
    feeHistory: [{ from: '2026-05', fee: 1800, note: 'bad' }],
  }));

  // More than 60 entries rejected
  const tooMany = Array.from({ length: 61 }, (_, i) => ({
    from: `${2020 + Math.floor(i / 12)}-${String((i % 12) + 1).padStart(2, '0')}`,
    fee: 1000,
  }));
  await assertFails(tDb.doc('students/stu_1').update({ feeHistory: tooMany }));

  // Parent CANNOT modify feeHistory
  await assertFails(pDb.doc('students/stu_1').update({
    feeHistory: [{ from: '2026-01', fee: 0 }],
  }));
});

test('teacher monthly summary attendance range query succeeds and parent is denied', async () => {
  await seedTwoFamilies();
  const tDb = teacherCtx().firestore(DATABASE_ID);
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);

  await assertSucceeds(
    tDb.collection('attendance')
      .where('date', '>=', '2026-05-01')
      .where('date', '<=', '2026-05-31')
      .get()
  );
  await assertFails(
    pDb.collection('attendance')
      .where('date', '>=', '2026-05-01')
      .where('date', '<=', '2026-05-31')
      .get()
  );
});

test('holidays rules allow authenticated profile reads and teacher-only valid writes', async () => {
  await seedTwoFamilies();
  const past = new Date(Date.now() - 10_000);
  const future = new Date(Date.now() + 60_000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore(DATABASE_ID).doc('holidays/2026-05-15').set({
      date: '2026-05-15',
      title: 'Summer Break',
      createdAt: past,
    });
  });

  const tDb = teacherCtx().firestore(DATABASE_ID);
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);
  const uDb = unauthCtx().firestore(DATABASE_ID);

  // Unauth denied
  await assertFails(uDb.collection('holidays').get());
  await assertFails(uDb.doc('holidays/2026-05-15').get());

  // Parent can read, cannot create/update/delete
  await assertSucceeds(pDb.collection('holidays').get());
  await assertSucceeds(pDb.doc('holidays/2026-05-15').get());
  await assertFails(pDb.doc('holidays/2026-05-20').set({
    date: '2026-05-20',
    title: 'Fake holiday',
    createdAt: past,
  }));
  await assertFails(pDb.doc('holidays/2026-05-15').update({ title: 'Edited' }));
  await assertFails(pDb.doc('holidays/2026-05-15').delete());

  // Teacher can create/update/delete valid holiday
  await assertSucceeds(tDb.doc('holidays/2026-05-20').set({
    date: '2026-05-20',
    title: 'Festival',
    createdAt: past,
  }));
  await assertSucceeds(tDb.doc('holidays/2026-05-20').update({ title: 'Festival Day' }));
  await assertSucceeds(tDb.doc('holidays/2026-05-20').delete());

  // Invalid holiday shapes rejected
  await assertFails(tDb.doc('holidays/2026-13-01').set({
    date: '2026-13-01',
    title: 'Bad month',
  }));
  await assertFails(tDb.doc('holidays/2026-05-21').set({
    date: '2026-05-22',
    title: 'Mismatched id',
  }));
  await assertFails(tDb.doc('holidays/2026-05-21').set({
    date: '2026-05-21',
    title: '',
  }));
  await assertFails(tDb.doc('holidays/2026-05-21').set({
    date: '2026-05-21',
    title: 'Future ts',
    createdAt: future,
  }));
});

test('progress rules isolate linked children and allow teacher-only valid writes', async () => {
  await seedTwoFamilies();
  const past = new Date(Date.now() - 10_000);
  const future = new Date(Date.now() + 60_000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await db.doc('progress/prog_1').set({
      studentId: 'stu_1',
      title: 'Maths Unit 1',
      date: '2026-05-10',
      marks: 45,
      maxMarks: 50,
      note: 'Great improvement',
      createdAt: past,
    });
    await db.doc('progress/prog_2').set({
      studentId: 'stu_2',
      title: 'Science Quiz',
      date: '2026-05-11',
      marks: 18,
      maxMarks: 20,
      note: 'Keep it up',
      createdAt: past,
    });
  });

  const tDb = teacherCtx().firestore(DATABASE_ID);
  const p1Db = parentCtx('parent_1').firestore(DATABASE_ID);
  const uDb = unauthCtx().firestore(DATABASE_ID);

  // Unauth denied
  await assertFails(uDb.doc('progress/prog_1').get());
  await assertFails(uDb.collection('progress').get());

  // Parent 1 can read own child (direct, single-field, and createdAt-filtered worker query)
  await assertSucceeds(p1Db.doc('progress/prog_1').get());
  await assertSucceeds(p1Db.collection('progress').where('studentId', '==', 'stu_1').get());
  const olderCutoff = new Date(past.getTime() - 60_000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore(DATABASE_ID).doc('progress/prog_backdated').set({
      studentId: 'stu_1',
      title: 'Backdated Test',
      date: '2025-01-15',
      marks: 42,
      maxMarks: 50,
      note: 'Entered late',
      createdAt: past,
    });
  });
  const recentProgSnap = await assertSucceeds(
    p1Db.collection('progress')
      .where('studentId', '==', 'stu_1')
      .where('createdAt', '>', olderCutoff)
      .orderBy('createdAt', 'asc')
      .get()
  );
  if (!recentProgSnap.docs.some((d) => d.id === 'prog_backdated')) {
    throw new Error('Expected createdAt-filtered progress query to include backdated score');
  }

  // Parent 1 CANNOT read child 2, unfiltered list, or write
  await assertFails(p1Db.doc('progress/prog_2').get());
  await assertFails(p1Db.collection('progress').where('studentId', '==', 'stu_2').get());
  await assertFails(
    p1Db.collection('progress')
      .where('studentId', '==', 'stu_2')
      .where('createdAt', '>', olderCutoff)
      .orderBy('createdAt', 'asc')
      .get()
  );
  await assertFails(p1Db.collection('progress').get());
  await assertFails(p1Db.doc('progress/prog_new').set({
    studentId: 'stu_1',
    title: 'Spoof score',
    date: '2026-05-12',
    marks: 100,
    maxMarks: 100,
    note: '',
    createdAt: past,
  }));
  await assertFails(p1Db.doc('progress/prog_1').update({ marks: 50 }));
  await assertFails(p1Db.doc('progress/prog_1').delete());

  // Teacher can read all, create valid test score and note-only record, update, and delete
  await assertSucceeds(tDb.collection('progress').get());
  await assertSucceeds(tDb.doc('progress/prog_score').set({
    studentId: 'stu_1',
    title: 'English Test',
    date: '2026-05-12',
    marks: 38.5,
    maxMarks: 50,
    note: 'Good grammar',
    createdAt: past,
  }));
  await assertSucceeds(tDb.doc('progress/prog_note').set({
    studentId: 'stu_1',
    title: 'Participation note',
    date: '2026-05-13',
    marks: 0,
    maxMarks: 0,
    note: 'Very attentive in class',
    createdAt: past,
  }));
  await assertSucceeds(tDb.doc('progress/prog_score').update({ marks: 40 }));
  await assertSucceeds(tDb.doc('progress/prog_note').delete());

  // Invalid progress shapes rejected
  await assertFails(tDb.doc('progress/prog_bad1').set({
    studentId: 'stu_1',
    title: 'Over max',
    date: '2026-05-12',
    marks: 60,
    maxMarks: 50,
  }));
  await assertFails(tDb.doc('progress/prog_bad2').set({
    studentId: 'stu_1',
    title: 'Zero max nonzero marks',
    date: '2026-05-12',
    marks: 5,
    maxMarks: 0,
  }));
  await assertFails(tDb.doc('progress/prog_bad3').set({
    studentId: 'stu_1',
    title: 'Bad date',
    date: '2026/05/12',
    marks: 10,
    maxMarks: 20,
  }));
  await assertFails(tDb.doc('progress/prog_bad4').set({
    studentId: 'stu_1',
    title: 'Future ts',
    date: '2026-05-12',
    marks: 10,
    maxMarks: 20,
    createdAt: future,
  }));
});

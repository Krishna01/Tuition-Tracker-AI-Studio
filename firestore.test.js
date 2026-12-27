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

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync('./firestore.rules', 'utf8'),
      host: '127.0.0.1',
      port: 8085,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

function teacherCtx() {
  return testEnv.authenticatedContext('teacher_uid', { email_verified: true });
}
function parentCtx(uid = 'parent_1') {
  return testEnv.authenticatedContext(uid, { email_verified: true });
}
function unauthCtx() {
  return testEnv.unauthenticatedContext();
}

async function seedTeacherAndStudent() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await db.doc('users/teacher_uid').set({
      role: 'TEACHER',
      name: 'Mrs. Sharma',
    });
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
    await db.doc('codes/ABCD2345').set({ studentId: 'stu_1' });
    await db.doc('students/stu_2').set({
      name: 'Diya',
      dob: '',
      joinDate: '2026-02-01',
      endDate: null,
      monthlyFee: 2000,
      guardianName: 'Meera',
      phone: '9123456789',
      grade: '9',
      subjects: 'Science',
      notes: '',
      parentCode: 'WXYZ6789',
      batchTime: '17:00',
    });
    await db.doc('codes/WXYZ6789').set({ studentId: 'stu_2' });
    await db.doc('users/parent_1').set({
      role: 'PARENT',
      name: 'Raj',
      studentIds: ['stu_1'],
      parentCode: 'ABCD2345',
    });
  });
}

test('unauthenticated users are denied everywhere', async () => {
  const db = unauthCtx().firestore(DATABASE_ID);
  await assertFails(db.doc('students/stu_1').get());
  await assertFails(db.doc('codes/ABCD2345').get());
  await assertFails(db.collection('announcements').get());
});

test('teacher can create profile and manage students, attendance, payments, presence, and settings', async () => {
  const db = teacherCtx().firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);
  await assertSucceeds(db.doc('users/teacher_uid').set({
    role: 'TEACHER',
    name: 'Mrs. Sharma',
    createdAt: now,
  }));
  await assertSucceeds(db.doc('students/stu_1').set({
    name: 'Aarav',
    dob: '',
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
  }));
  await assertSucceeds(db.doc('codes/ABCD2345').set({ studentId: 'stu_1' }));
  await assertSucceeds(db.doc('attendance/stu_1_2026-05-01').set({
    studentId: 'stu_1',
    date: '2026-05-01',
    present: true,
  }));
  await assertSucceeds(db.doc('payments/pay_1').set({
    studentId: 'stu_1',
    date: '2026-05-01',
    amount: 1500,
    mode: 'UPI',
    note: 'May fee',
    createdAt: now,
  }));
  await assertSucceeds(db.doc('presence/stu_1').set({
    date: '2026-05-01',
    entryAt: now,
    exitAt: null,
  }));
  await assertSucceeds(db.doc('settings/payment').set({
    upiId: 'sharma@okaxis',
    payeeName: 'Mrs Sharma',
    centreName: 'Bright Tuition',
  }));
  await assertSucceeds(db.doc('announcements/ann_1').set({
    title: 'Holiday tomorrow',
    body: 'No classes',
    date: '2026-05-01',
    audience: 'ALL',
    validUntil: '',
    createdAt: now,
  }));
});

test('parent registration requires valid invite code and prevents role escalation', async () => {
  await seedTeacherAndStudent();
  const newParentDb = parentCtx('parent_2').firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  await assertFails(newParentDb.doc('users/parent_2').set({
    role: 'PARENT',
    name: 'Meera',
    studentIds: ['stu_2'],
    parentCode: 'BAD00000',
    createdAt: now,
  }));

  await assertSucceeds(newParentDb.doc('users/parent_2').set({
    role: 'PARENT',
    name: 'Meera',
    studentIds: ['stu_2'],
    parentCode: 'WXYZ6789',
    createdAt: now,
  }));

  await assertFails(newParentDb.collection('codes').get());
  await assertFails(newParentDb.collection('users').get());

  await assertFails(newParentDb.doc('users/parent_2').update({
    role: 'TEACHER',
  }));

  await assertSucceeds(newParentDb.doc('users/parent_2').update({
    studentIds: ['stu_2', 'stu_1'],
    lastCode: 'ABCD2345',
  }));
});

test('parent isolation: can only read/write own child data', async () => {
  await seedTeacherAndStudent();
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(pDb.doc('students/stu_1').get());
  await assertSucceeds(pDb.doc('students/stu_1').update({
    guardianName: 'Rajesh',
    phone: '9876543211',
  }));

  await assertFails(pDb.doc('students/stu_2').get());
  await assertFails(pDb.doc('students/stu_1').update({
    monthlyFee: 0,
  }));

  await assertFails(pDb.doc('payments/p_fake').set({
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
});

test('parent payment claim workflow and teacher approval', async () => {
  await seedTeacherAndStudent();
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);
  const tDb = teacherCtx().firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  await assertFails(pDb.doc('paymentClaims/c_bad').set({
    studentId: 'stu_1',
    amount: 1500,
    date: '2026-05-01',
    status: 'CONFIRMED',
  }));

  await assertSucceeds(pDb.doc('paymentClaims/c_1').set({
    studentId: 'stu_1',
    amount: 1500,
    date: '2026-05-01',
    note: 'UTR 123',
    status: 'PENDING',
    proofName: '',
    proofMime: '',
    createdAt: now,
  }));

  await assertFails(pDb.doc('paymentClaims/c_1').update({
    status: 'CONFIRMED',
  }));

  await assertSucceeds(tDb.doc('paymentClaims/c_1').update({
    status: 'CONFIRMED',
    decidedAt: now,
  }));
});

test('homework and chat role enforcement', async () => {
  await seedTeacherAndStudent();
  const pDb = parentCtx('parent_1').firestore(DATABASE_ID);
  const tDb = teacherCtx().firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  await assertFails(pDb.doc('homework/hw_bad').set({
    studentId: 'stu_1',
    title: 'Sheet',
    fileName: 'a.pdf',
    mime: 'application/pdf',
    sizeKb: 10,
    uploadedBy: 'Teacher',
    date: '2026-05-01',
    dueDate: '',
  }));
  await assertSucceeds(pDb.doc('homework/hw_1').set({
    studentId: 'stu_1',
    title: 'My sheet',
    fileName: 'a.pdf',
    mime: 'application/pdf',
    sizeKb: 10,
    uploadedBy: 'Parent',
    date: '2026-05-01',
    dueDate: '',
    createdAt: now,
  }));

  await assertFails(pDb.doc('messages/m_bad').set({
    studentId: 'stu_1',
    text: 'Fake teacher msg',
    senderRole: 'TEACHER',
    senderName: 'Mrs. Sharma',
  }));
  await assertSucceeds(pDb.doc('messages/m_1').set({
    studentId: 'stu_1',
    text: 'Aarav will be on leave today.',
    senderRole: 'PARENT',
    senderName: 'Raj',
    createdAt: now,
  }));
  await assertSucceeds(pDb.doc('chats/stu_1').set({
    lastText: 'Aarav will be on leave today.',
    lastAt: now,
    lastSenderRole: 'PARENT',
    lastSenderName: 'Raj',
  }, { merge: true }));

  await assertSucceeds(tDb.collection('messages').where('studentId', '==', 'stu_1').get());
  await assertSucceeds(tDb.doc('messages/m_2').set({
    studentId: 'stu_1',
    text: 'Noted!',
    senderRole: 'TEACHER',
    senderName: 'Mrs. Sharma',
    createdAt: now,
  }));
});

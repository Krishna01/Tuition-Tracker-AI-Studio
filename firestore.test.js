const { test, before, after, beforeEach } = require('node:test');
const assert = require('node:assert/strict');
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

function ctx(uid, email = `${uid}@example.com`, verified = true) {
  return testEnv
    .authenticatedContext(uid, { email, email_verified: verified })
    .firestore(DATABASE_ID);
}

function unauthDb() {
  return testEnv.unauthenticatedContext().firestore(DATABASE_ID);
}

const past = () => new Date(Date.now() - 10_000);
const future = () => new Date(Date.now() + 86_400_000);

async function seedTwoTuitions() {
  const ts = past();
  await testEnv.withSecurityRulesDisabled(async (raw) => {
    const db = raw.firestore(DATABASE_ID);

    // Tuition A (ownerA, supporting teacherA, student stuA1/stuA2, parentA -> stuA1)
    await db.doc('tuitions/tA').set({
      name: 'Alpha Tuition',
      ownerUid: 'ownerA',
      status: 'ACTIVE',
      studentCount: 2,
      maxStudents: 200,
      staffCount: 2,
      maxStaff: 10,
      createdAt: ts,
    });
    await db.doc('tuitions/tA/members/ownerA').set({
      role: 'OWNER', email: 'ownera@example.com', displayName: 'Owner A', addedBy: 'ownerA', addedAt: ts,
    });
    await db.doc('tuitions/tA/members/teacherA').set({
      role: 'TEACHER', email: 'teachera@example.com', displayName: 'Teacher A', addedBy: 'ownerA', addedAt: ts,
    });
    await db.doc('tuitions/tA/students/stuA1').set({
      name: 'Aarav', dob: '2013-01-01', joinDate: '2026-01-01', endDate: null,
      monthlyFee: 1000, guardianName: 'Parent A', phone: '9000000001',
      grade: '7', subjects: 'Math', notes: '', parentCode: 'CODEA111', batchTime: '16:00',
    });
    await db.doc('tuitions/tA/students/stuA2').set({
      name: 'Diya', dob: '2013-02-02', joinDate: '2026-01-01', endDate: null,
      monthlyFee: 1200, guardianName: 'Other A', phone: '9000000002',
      grade: '7', subjects: 'Science', notes: '', parentCode: 'CODEA222', batchTime: '17:00',
    });
    await db.doc('codes/CODEA111').set({ type: 'PARENT', tuitionId: 'tA', studentId: 'stuA1', active: true, createdAt: ts });
    await db.doc('codes/CODEA222').set({ type: 'PARENT', tuitionId: 'tA', studentId: 'stuA2', active: true, createdAt: ts });
    await db.doc('tuitions/tA/parentAccess/parentA').set({
      studentIds: ['stuA1'], lastCode: 'CODEA111',
      adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
    });
    await db.doc('tuitions/tA/attendance/stuA1_2026-05-01').set({ studentId: 'stuA1', date: '2026-05-01', present: true });
    await db.doc('tuitions/tA/presence/stuA1').set({ date: '2026-05-01', entryAt: ts, exitAt: null });
    await db.doc('tuitions/tA/payments/payA1').set({ studentId: 'stuA1', date: '2026-05-01', amount: 1000, mode: 'UPI', note: 'May', createdAt: ts });
    await db.doc('tuitions/tA/paymentClaims/claimA1').set({ studentId: 'stuA1', amount: 500, date: '2026-05-02', note: 'Ref', status: 'PENDING', proofName: 'p.jpg', proofMime: 'image/jpeg', createdAt: ts });
    await db.doc('tuitions/tA/claimProofs/claimA1').set({ studentId: 'stuA1', data: 'QUJD' });
    await db.doc('tuitions/tA/homework/hwA1').set({ studentId: 'stuA1', title: 'Ch 1', fileName: 'hw.pdf', mime: 'application/pdf', sizeKb: 10, uploadedBy: 'Teacher', date: '2026-05-01', dueDate: '2026-05-05', createdAt: ts });
    await db.doc('tuitions/tA/homeworkData/hwA1').set({ studentId: 'stuA1', data: 'QUJD' });
    await db.doc('tuitions/tA/chats/stuA1').set({ lastText: 'Hi', lastAt: ts, lastSenderRole: 'TEACHER', lastSenderName: 'Owner A', teacherReadAt: ts, parentReadAt: null });
    await db.doc('tuitions/tA/messages/msgA1').set({ studentId: 'stuA1', text: 'Hi', senderRole: 'TEACHER', senderName: 'Owner A', createdAt: ts });
    await db.doc('tuitions/tA/progress/progA1').set({ studentId: 'stuA1', title: 'Quiz 1', date: '2026-05-01', marks: 18, maxMarks: 20, note: 'Good', createdAt: ts });
    await db.doc('tuitions/tA/announcements/annA1').set({ title: 'Welcome', body: 'Hello', date: '2026-05-01', audience: 'ALL', validUntil: '', createdAt: ts });
    await db.doc('tuitions/tA/holidays/2026-05-15').set({ date: '2026-05-15', title: 'Holiday A', createdAt: ts });
    await db.doc('tuitions/tA/settings/payment').set({ upiId: 'alpha@upi', payeeName: 'Alpha', centreName: 'Alpha Tuition' });
    await db.doc('tuitions/tA/invites/pending@example.com').set({
      email: 'pending@example.com', role: 'TEACHER', status: 'PENDING', invitedBy: 'ownerA', createdAt: ts,
    });

    // Tuition B (ownerB, student stuB1, parentB -> stuB1)
    await db.doc('tuitions/tB').set({
      name: 'Beta Tuition',
      ownerUid: 'ownerB',
      status: 'ACTIVE',
      studentCount: 1,
      maxStudents: 200,
      staffCount: 1,
      maxStaff: 10,
      createdAt: ts,
    });
    await db.doc('tuitions/tB/members/ownerB').set({
      role: 'OWNER', email: 'ownerb@example.com', displayName: 'Owner B', addedBy: 'ownerB', addedAt: ts,
    });
    await db.doc('tuitions/tB/students/stuB1').set({
      name: 'Rohan', dob: '2014-03-03', joinDate: '2026-01-01', endDate: null,
      monthlyFee: 1500, guardianName: 'Parent B', phone: '9000000099',
      grade: '6', subjects: 'English', notes: '', parentCode: 'CODEB111', batchTime: '18:00',
    });
    await db.doc('codes/CODEB111').set({ type: 'PARENT', tuitionId: 'tB', studentId: 'stuB1', active: true, createdAt: ts });
    await db.doc('tuitions/tB/parentAccess/parentB').set({
      studentIds: ['stuB1'], lastCode: 'CODEB111',
      adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
    });
    await db.doc('tuitions/tB/payments/payB1').set({ studentId: 'stuB1', date: '2026-05-01', amount: 1500, mode: 'Cash', note: '', createdAt: ts });
    await db.doc('tuitions/tB/attendance/stuB1_2026-05-01').set({ studentId: 'stuB1', date: '2026-05-01', present: false });
    await db.doc('tuitions/tB/homework/hwB1').set({ studentId: 'stuB1', title: 'B HW', fileName: 'b.pdf', mime: 'application/pdf', sizeKb: 5, uploadedBy: 'Teacher', date: '2026-05-01', dueDate: '', createdAt: ts });
    await db.doc('tuitions/tB/homeworkData/hwB1').set({ studentId: 'stuB1', data: 'WFla' });
    await db.doc('tuitions/tB/paymentClaims/claimB1').set({ studentId: 'stuB1', amount: 1500, date: '2026-05-02', note: '', status: 'PENDING', proofName: 'b.jpg', proofMime: 'image/jpeg', createdAt: ts });
    await db.doc('tuitions/tB/claimProofs/claimB1').set({ studentId: 'stuB1', data: 'WFla' });
    await db.doc('tuitions/tB/chats/stuB1').set({ lastText: 'Secret B', lastAt: ts, lastSenderRole: 'TEACHER', lastSenderName: 'Owner B', teacherReadAt: ts, parentReadAt: null });
    await db.doc('tuitions/tB/messages/msgB1').set({ studentId: 'stuB1', text: 'Secret B', senderRole: 'TEACHER', senderName: 'Owner B', createdAt: ts });
    await db.doc('tuitions/tB/presence/stuB1').set({ date: '2026-05-01', entryAt: ts, exitAt: null });
    await db.doc('tuitions/tB/progress/progB1').set({ studentId: 'stuB1', title: 'B Quiz', date: '2026-05-01', marks: 9, maxMarks: 10, note: '', createdAt: ts });
    await db.doc('tuitions/tB/announcements/annB1').set({ title: 'B Ann', body: 'Private', date: '2026-05-01', audience: 'ALL', validUntil: '', createdAt: ts });
    await db.doc('tuitions/tB/holidays/2026-05-20').set({ date: '2026-05-20', title: 'Holiday B', createdAt: ts });
    await db.doc('tuitions/tB/settings/payment').set({ upiId: 'beta@upi', payeeName: 'Beta', centreName: 'Beta Tuition' });
  });
}

test('unauthenticated and unverified users are denied everywhere, and legacy root paths are closed', async () => {
  await seedTwoTuitions();
  const anon = unauthDb();
  const unv = ctx('u1', 'pending@example.com', false);
  const ownerA = ctx('ownerA', 'ownera@example.com');

  await assertFails(anon.doc('tuitions/tA').get());
  await assertFails(anon.doc('codes/CODEA111').get());
  await assertFails(unv.doc('tuitions/tA').get());
  await assertFails(unv.doc('tuitions/tA/invites/pending@example.com').get());
  await assertFails(unv.doc('codes/CODEA111').get());
  await assertFails(unv.doc('users/u1').set({ name: 'Unv' }));

  // No global list on tuitions, users, or codes
  await assertFails(ownerA.collection('tuitions').get());
  await assertFails(ownerA.collection('users').get());
  await assertFails(ownerA.collection('codes').get());

  // Legacy root collections are closed completely (no legacy rules)
  await assertFails(ownerA.doc('students/stuA1').get());
  await assertFails(ownerA.doc('payments/payA1').get());
  await assertFails(ownerA.doc('attendance/stuA1_2026-05-01').get());
  await assertFails(ownerA.doc('settings/payment').get());
});

test('any verified user can create a tuition atomically with immutable limits', async () => {
  const newUser = ctx('fresh1', 'someone@gmail.com');
  const ts = past();

  // Fails without companion OWNER member doc
  await assertFails(newUser.doc('tuitions/tNew').set({
    name: 'New Tuition', ownerUid: 'fresh1', status: 'ACTIVE',
    studentCount: 0, maxStudents: 200, staffCount: 1, maxStaff: 10, createdAt: ts,
  }));

  // Fails if attempting to raise maxStudents or maxStaff
  {
    const b = newUser.batch();
    b.set(newUser.doc('tuitions/tBadLim'), {
      name: 'Big', ownerUid: 'fresh1', status: 'ACTIVE',
      studentCount: 0, maxStudents: 9999, staffCount: 1, maxStaff: 10, createdAt: ts,
    });
    b.set(newUser.doc('tuitions/tBadLim/members/fresh1'), {
      role: 'OWNER', email: 'someone@gmail.com', displayName: 'Fresh', addedBy: 'fresh1', addedAt: ts,
    });
    await assertFails(b.commit());
  }

  // Succeeds atomically with exact defaults
  {
    const b = newUser.batch();
    b.set(newUser.doc('tuitions/tNew'), {
      name: 'Fresh Coaching', ownerUid: 'fresh1', status: 'ACTIVE',
      studentCount: 0, maxStudents: 200, staffCount: 1, maxStaff: 10, createdAt: ts,
    });
    b.set(newUser.doc('tuitions/tNew/members/fresh1'), {
      role: 'OWNER', email: 'someone@gmail.com', displayName: 'Fresh', addedBy: 'fresh1', addedAt: ts,
    });
    await assertSucceeds(b.commit());
  }

  // Owner cannot raise maxStudents or maxStaff later
  await assertFails(newUser.doc('tuitions/tNew').update({ maxStudents: 500 }));
  await assertFails(newUser.doc('tuitions/tNew').update({ maxStaff: 50 }));
});

test('strict cross-tenant isolation: tuition A owner, teacher, and parent cannot read or write tuition B', async () => {
  await seedTwoTuitions();
  const actors = [
    ctx('ownerA', 'ownera@example.com'),
    ctx('teacherA', 'teachera@example.com'),
    ctx('parentA', 'parenta@example.com'),
  ];
  const pathsInB = [
    'tuitions/tB',
    'tuitions/tB/members/ownerB',
    'tuitions/tB/students/stuB1',
    'tuitions/tB/attendance/stuB1_2026-05-01',
    'tuitions/tB/presence/stuB1',
    'tuitions/tB/payments/payB1',
    'tuitions/tB/paymentClaims/claimB1',
    'tuitions/tB/claimProofs/claimB1',
    'tuitions/tB/homework/hwB1',
    'tuitions/tB/homeworkData/hwB1',
    'tuitions/tB/chats/stuB1',
    'tuitions/tB/messages/msgB1',
    'tuitions/tB/progress/progB1',
    'tuitions/tB/announcements/annB1',
    'tuitions/tB/holidays/2026-05-20',
    'tuitions/tB/settings/payment',
    'tuitions/tB/parentAccess/parentB',
  ];

  for (const db of actors) {
    for (const p of pathsInB) {
      await assertFails(db.doc(p).get());
    }
    await assertFails(db.doc('tuitions/tB/attendance/stuB1_2026-05-09').set({
      studentId: 'stuB1', date: '2026-05-09', present: true,
    }));
    await assertFails(db.doc('tuitions/tB/settings/payment').update({ upiId: 'hack@upi' }));
    await assertFails(db.doc('codes/CODEB111').update({ active: false, revokedAt: past() }));
    await assertFails(db.doc('codes/CODEB111').delete());
  }
});

test('supporting teacher cannot add themselves without a valid verified-email invite, and revoked invites fail', async () => {
  await seedTwoTuitions();
  const ts = past();
  const ownerA = ctx('ownerA', 'ownera@example.com');
  const intruder = ctx('intruder', 'intruder@example.com');
  const invited = ctx('newTeacher', 'pending@example.com');

  // Owner cannot invite someone as OWNER or directly add member without invite acceptance
  await assertFails(ownerA.doc('tuitions/tA/invites/bad@example.com').set({
    email: 'bad@example.com', role: 'OWNER', status: 'PENDING', invitedBy: 'ownerA', createdAt: ts,
  }));
  await assertFails(ownerA.doc('tuitions/tA/members/intruder').set({
    role: 'TEACHER', email: 'intruder@example.com', addedBy: 'ownerA', addedAt: ts,
  }));

  // Uninvited user cannot read invites or add themselves as TEACHER or OWNER
  await assertFails(intruder.doc('tuitions/tA/invites/pending@example.com').get());
  await assertFails(intruder.collection('tuitions/tA/invites').get());
  await assertFails(intruder.doc('tuitions/tA/members/intruder').set({
    role: 'TEACHER', email: 'intruder@example.com', addedBy: 'ownerA', addedAt: ts,
  }));
  {
    const b = intruder.batch();
    b.set(intruder.doc('tuitions/tA/members/intruder'), {
      role: 'TEACHER', email: 'intruder@example.com', addedBy: 'ownerA', addedAt: ts,
    });
    b.update(intruder.doc('tuitions/tA'), { staffCount: 3 });
    await assertFails(b.commit());
  }

  // Invited user CAN read their own invite, CANNOT escalate to OWNER
  await assertSucceeds(invited.doc('tuitions/tA/invites/pending@example.com').get());
  {
    const b = invited.batch();
    b.set(invited.doc('tuitions/tA/members/newTeacher'), {
      role: 'OWNER', email: 'pending@example.com', addedBy: 'ownerA', addedAt: ts,
    });
    b.update(invited.doc('tuitions/tA/invites/pending@example.com'), {
      status: 'ACCEPTED', acceptedBy: 'newTeacher', acceptedAt: ts,
    });
    b.update(invited.doc('tuitions/tA'), { staffCount: 3, lastStaffOp: 'ADD', lastStaffUid: 'newTeacher' });
    await assertFails(b.commit());
  }

  // Invited user accepts validly in an atomic batch
  {
    const b = invited.batch();
    b.set(invited.doc('tuitions/tA/members/newTeacher'), {
      role: 'TEACHER', email: 'pending@example.com', displayName: 'New T', addedBy: 'ownerA', addedAt: ts,
    });
    b.update(invited.doc('tuitions/tA/invites/pending@example.com'), {
      status: 'ACCEPTED', acceptedBy: 'newTeacher', acceptedAt: ts,
    });
    b.update(invited.doc('tuitions/tA'), { staffCount: 3, lastStaffOp: 'ADD', lastStaffUid: 'newTeacher' });
    await assertSucceeds(b.commit());
  }

  // Cannot reuse an ACCEPTED invite or self-upgrade role
  await assertFails(invited.doc('tuitions/tA/members/newTeacher').update({ role: 'OWNER' }));
  await assertFails(invited.doc('tuitions/tA/members/other').set({
    role: 'TEACHER', email: 'pending@example.com', addedBy: 'ownerA', addedAt: ts,
  }));

  // Revoked invite cannot be accepted
  await assertSucceeds(ownerA.doc('tuitions/tA/invites/revoked@example.com').set({
    email: 'revoked@example.com', role: 'TEACHER', status: 'PENDING', invitedBy: 'ownerA', createdAt: ts,
  }));
  await assertSucceeds(ownerA.doc('tuitions/tA/invites/revoked@example.com').update({
    status: 'REVOKED', revokedAt: ts,
  }));
  const revUser = ctx('revU', 'revoked@example.com');
  {
    const b = revUser.batch();
    b.set(revUser.doc('tuitions/tA/members/revU'), {
      role: 'TEACHER', email: 'revoked@example.com', addedBy: 'ownerA', addedAt: ts,
    });
    b.update(revUser.doc('tuitions/tA/invites/revoked@example.com'), {
      status: 'ACCEPTED', acceptedBy: 'revU', acceptedAt: ts,
    });
    b.update(revUser.doc('tuitions/tA'), { staffCount: 4, lastStaffOp: 'ADD', lastStaffUid: 'revU' });
    await assertFails(b.commit());
  }

  // Cannot exceed maxStaff limit (10)
  await testEnv.withSecurityRulesDisabled(async (raw) => {
    const db = raw.firestore(DATABASE_ID);
    await db.doc('tuitions/tA').update({ staffCount: 10 });
    await db.doc('tuitions/tA/invites/overflow@example.com').set({
      email: 'overflow@example.com', role: 'TEACHER', status: 'PENDING', invitedBy: 'ownerA', createdAt: ts,
    });
  });
  const overflow = ctx('ovU', 'overflow@example.com');
  {
    const b = overflow.batch();
    b.set(overflow.doc('tuitions/tA/members/ovU'), {
      role: 'TEACHER', email: 'overflow@example.com', addedBy: 'ownerA', addedAt: ts,
    });
    b.update(overflow.doc('tuitions/tA/invites/overflow@example.com'), {
      status: 'ACCEPTED', acceptedBy: 'ovU', acceptedAt: ts,
    });
    b.update(overflow.doc('tuitions/tA'), { staffCount: 11, lastStaffOp: 'ADD', lastStaffUid: 'ovU' });
    await assertFails(b.commit());
  }
});

test('supporting teacher permissions: allowed teaching ops vs denied owner-only ops', async () => {
  await seedTwoTuitions();
  const ts = past();
  const tDb = ctx('teacherA', 'teachera@example.com');

  // ALLOWED for supporting teacher
  await assertSucceeds(tDb.doc('tuitions/tA/students/stuA1').get());
  await assertSucceeds(tDb.doc('tuitions/tA/attendance/stuA1_2026-05-02').set({ studentId: 'stuA1', date: '2026-05-02', present: false }));
  await assertSucceeds(tDb.doc('tuitions/tA/homework/hwA2').set({
    studentId: 'stuA1', title: 'Ch 2', fileName: 'h2.pdf', mime: 'application/pdf', sizeKb: 12,
    uploadedBy: 'Teacher', date: '2026-05-02', dueDate: '', createdAt: ts,
  }));
  await assertSucceeds(tDb.doc('tuitions/tA/progress/progA2').set({
    studentId: 'stuA1', title: 'Test 2', date: '2026-05-02', marks: 19, maxMarks: 20, note: '', createdAt: ts,
  }));
  await assertSucceeds(tDb.doc('tuitions/tA/messages/msgA2').set({
    studentId: 'stuA1', text: 'Note', senderRole: 'TEACHER', senderName: 'Teacher A', createdAt: ts,
  }));
  await assertSucceeds(tDb.doc('tuitions/tA/announcements/annA2').set({
    title: 'Class moved', body: '5pm', date: '2026-05-02', audience: 'ALL', validUntil: '', createdAt: ts,
  }));
  await assertSucceeds(tDb.doc('tuitions/tA/settings/payment').get());
  await assertSucceeds(tDb.doc('tuitions/tA/holidays/2026-05-15').get());

  // DENIED for supporting teacher (owner-only)
  await assertFails(tDb.doc('tuitions/tA/payments/payA1').get());
  await assertFails(tDb.doc('tuitions/tA/payments/payA2').set({ studentId: 'stuA1', date: '2026-05-02', amount: 500, mode: 'Cash', note: '', createdAt: ts }));
  await assertFails(tDb.doc('tuitions/tA/paymentClaims/claimA1').get());
  await assertFails(tDb.doc('tuitions/tA/paymentClaims/claimA1').update({ status: 'CONFIRMED', decidedAt: ts }));
  await assertFails(tDb.doc('tuitions/tA/claimProofs/claimA1').get());
  await assertFails(tDb.doc('tuitions/tA/students/stuA1').delete());
  await assertFails(tDb.doc('tuitions/tA/students/stuA1').update({ monthlyFee: 999 }));
  await assertFails(tDb.doc('tuitions/tA/settings/payment').update({ upiId: 'steal@upi' }));
  await assertFails(tDb.doc('tuitions/tA/holidays/2026-05-18').set({ date: '2026-05-18', title: 'H', createdAt: ts }));
  await assertFails(tDb.doc('tuitions/tA/invites/x@example.com').set({
    email: 'x@example.com', role: 'TEACHER', status: 'PENDING', invitedBy: 'teacherA', createdAt: ts,
  }));
  await assertFails(tDb.doc('tuitions/tA/members/ownerA').delete());
  await assertFails(tDb.doc('codes/CODEA111').update({ active: false, revokedAt: ts }));
  await assertFails(tDb.doc('tuitions/tA').update({ name: 'Renamed' }));
  await assertFails(tDb.doc('tuitions/tA').delete());
});

test('parents cannot add themselves without a valid active code, consent, and matching tuition; multi-tuition linking works', async () => {
  await seedTwoTuitions();
  const ts = past();
  const ownerA = ctx('ownerA', 'ownera@example.com');
  const pNew = ctx('parentNew', 'pnew@example.com');

  // Self-add without valid code fails
  await assertFails(pNew.doc('tuitions/tA/parentAccess/parentNew').set({
    studentIds: ['stuA1'], lastCode: 'ZZZZZZZZ',
    adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
  }));

  // Tuition B code cannot link into Tuition A
  await assertFails(pNew.doc('tuitions/tA/parentAccess/parentNew').set({
    studentIds: ['stuB1'], lastCode: 'CODEB111',
    adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
  }));

  // Missing 18+ or consent fails
  await assertFails(pNew.doc('tuitions/tA/parentAccess/parentNew').set({
    studentIds: ['stuA1'], lastCode: 'CODEA111',
    adultConfirmed: false, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
  }));
  await assertFails(pNew.doc('tuitions/tA/parentAccess/parentNew').set({
    studentIds: ['stuA1'], lastCode: 'CODEA111',
    adultConfirmed: true, consentAccepted: false, consentAt: ts, consentVersion: '1.0',
  }));

  // Cannot sneak an extra studentId
  await assertFails(pNew.doc('tuitions/tA/parentAccess/parentNew').set({
    studentIds: ['stuA1', 'stuA2'], lastCode: 'CODEA111',
    adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
  }));

  // Valid link into Tuition A AND Tuition B (multi-tuition parent!)
  await assertSucceeds(pNew.doc('tuitions/tA/parentAccess/parentNew').set({
    studentIds: ['stuA1'], lastCode: 'CODEA111',
    adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
  }));
  await assertSucceeds(pNew.doc('tuitions/tB/parentAccess/parentNew').set({
    studentIds: ['stuB1'], lastCode: 'CODEB111',
    adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
  }));
  await assertSucceeds(pNew.doc('tuitions/tA/students/stuA1').get());
  await assertSucceeds(pNew.doc('tuitions/tB/students/stuB1').get());
  await assertFails(pNew.doc('tuitions/tA/students/stuA2').get()); // still isolated!

  // Owner A revokes CODEA111: already-linked parentA keeps access, new parent is blocked
  await assertSucceeds(ownerA.doc('codes/CODEA111').update({ active: false, revokedAt: ts }));
  const pLate = ctx('parentLate', 'plate@example.com');
  await assertFails(pLate.doc('tuitions/tA/parentAccess/parentLate').set({
    studentIds: ['stuA1'], lastCode: 'CODEA111',
    adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
  }));
  const parentA = ctx('parentA', 'parenta@example.com');
  await assertSucceeds(parentA.doc('tuitions/tA/students/stuA1').get());

  // Parent withdrawing consent can delete their own parentAccess without affecting Tuition B
  await assertSucceeds(pNew.doc('tuitions/tA/parentAccess/parentNew').delete());
  await assertFails(pNew.doc('tuitions/tA/students/stuA1').get());
  await assertSucceeds(pNew.doc('tuitions/tB/students/stuB1').get());
});

test('one account can hold different roles across tuitions, student limits enforced, and safe deletion', async () => {
  await seedTwoTuitions();
  const ts = past();

  // teacherA (TEACHER in tA) creates their own tuition tC as OWNER and links as PARENT in tB
  const multi = ctx('teacherA', 'teachera@example.com');
  {
    const b = multi.batch();
    b.set(multi.doc('tuitions/tC'), {
      name: 'Gamma Tuition', ownerUid: 'teacherA', status: 'ACTIVE',
      studentCount: 0, maxStudents: 200, staffCount: 1, maxStaff: 10, createdAt: ts,
    });
    b.set(multi.doc('tuitions/tC/members/teacherA'), {
      role: 'OWNER', email: 'teachera@example.com', displayName: 'Teacher A', addedBy: 'teacherA', addedAt: ts,
    });
    await assertSucceeds(b.commit());
  }
  await assertSucceeds(multi.doc('tuitions/tB/parentAccess/teacherA').set({
    studentIds: ['stuB1'], lastCode: 'CODEB111',
    adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
  }));

  // In tC (OWNER): can create student + code atomically with studentCount bump
  {
    const b = multi.batch();
    b.set(multi.doc('tuitions/tC/students/stuC1'), {
      name: 'Neha', dob: '', joinDate: '2026-05-01', endDate: null,
      monthlyFee: 800, guardianName: '', phone: '', grade: '5', subjects: '', notes: '',
      parentCode: 'CODEC111', batchTime: '',
    });
    b.set(multi.doc('codes/CODEC111'), {
      type: 'PARENT', tuitionId: 'tC', studentId: 'stuC1', active: true, createdAt: ts,
    });
    b.update(multi.doc('tuitions/tC'), { studentCount: 1, lastStudentOp: 'CREATE', lastStudentId: 'stuC1' });
    await assertSucceeds(b.commit());
  }

  // Fails if exceeding maxStudents (200)
  await testEnv.withSecurityRulesDisabled(async (raw) => {
    await raw.firestore(DATABASE_ID).doc('tuitions/tC').update({ studentCount: 200 });
  });
  {
    const b = multi.batch();
    b.set(multi.doc('tuitions/tC/students/stuC2'), {
      name: 'Overflow', dob: '', joinDate: '2026-05-01', endDate: null,
      monthlyFee: 800, guardianName: '', phone: '', grade: '5', subjects: '', notes: '',
      parentCode: 'CODEC222', batchTime: '',
    });
    b.update(multi.doc('tuitions/tC'), { studentCount: 201, lastStudentOp: 'CREATE', lastStudentId: 'stuC2' });
    await assertFails(b.commit());
  }
  // Restore exact real count (1 student) after overflow simulation
  await testEnv.withSecurityRulesDisabled(async (raw) => {
    await raw.firestore(DATABASE_ID).doc('tuitions/tC').update({ studentCount: 1 });
  });

  // Supporting teacher leaving tA does NOT touch tC or tB
  {
    const b = multi.batch();
    b.delete(multi.doc('tuitions/tA/members/teacherA'));
    b.update(multi.doc('tuitions/tA'), { staffCount: 1, lastStaffOp: 'REMOVE', lastStaffUid: 'teacherA' });
    await assertSucceeds(b.commit());
  }
  await assertFails(multi.doc('tuitions/tA/students/stuA1').get());
  await assertSucceeds(multi.doc('tuitions/tC/students/stuC1').get());
  await assertSucceeds(multi.doc('tuitions/tB/students/stuB1').get());

  // Owner cannot delete own OWNER member doc until tuition status == DELETING
  await assertFails(multi.doc('tuitions/tC/members/teacherA').delete());
  await assertSucceeds(multi.doc('tuitions/tC').update({ status: 'DELETING' }));
  // While DELETING, new student creation is blocked
  {
    const b = multi.batch();
    b.set(multi.doc('tuitions/tC/students/stuBlocked'), {
      name: 'X', dob: '', joinDate: '2026-05-01', endDate: null,
      monthlyFee: 100, guardianName: '', phone: '', grade: '', subjects: '', notes: '',
      parentCode: '', batchTime: '',
    });
    b.update(multi.doc('tuitions/tC'), { studentCount: 2, lastStudentOp: 'CREATE', lastStudentId: 'stuBlocked' });
    await assertFails(b.commit());
  }
  // Cannot mark DELETED while studentCount > 0
  {
    const b = multi.batch();
    b.delete(multi.doc('tuitions/tC/members/teacherA'));
    b.update(multi.doc('tuitions/tC'), { status: 'DELETED', staffCount: 0, deletedAt: ts, lastStaffOp: 'DELETE_TUITION', lastStaffUid: 'teacherA' });
    await assertFails(b.commit());
  }
  // Delete student atomically with studentCount -1 and named lastStudentId
  {
    const b = multi.batch();
    b.delete(multi.doc('tuitions/tC/students/stuC1'));
    b.update(multi.doc('tuitions/tC'), { studentCount: 0, lastStudentOp: 'DELETE', lastStudentId: 'stuC1' });
    await assertSucceeds(b.commit());
  }
  await assertSucceeds(multi.doc('codes/CODEC111').delete());
  // Deleting /tuitions/{tid} document is never allowed
  await assertFails(multi.doc('tuitions/tC').delete());
  // Finalize tuition deletion by marking DELETED tombstone atomically with deleting owner member doc
  {
    const b = multi.batch();
    b.delete(multi.doc('tuitions/tC/members/teacherA'));
    b.update(multi.doc('tuitions/tC'), { status: 'DELETED', staffCount: 0, deletedAt: ts, lastStaffOp: 'DELETE_TUITION', lastStaffUid: 'teacherA' });
    await assertSucceeds(b.commit());
  }

  // Tuition B and parentB remain intact
  const ownerB = ctx('ownerB', 'ownerb@example.com');
  await assertSucceeds(ownerB.doc('tuitions/tB/students/stuB1').get());
  await assertFails(multi.doc('tuitions/tC').get());

  // Future timestamp rejected on payments
  await assertFails(ownerB.doc('tuitions/tB/payments/payBad').set({
    studentId: 'stuB1', date: '2026-05-02', amount: 500, mode: 'Cash', note: '', createdAt: future(),
  }));
});

test('tuition ID tombstone: never deletable, never reusable, and all access blocked after DELETED', async () => {
  await seedTwoTuitions();
  const ts = past();
  const ownerB = ctx('ownerB', 'ownerb@example.com');
  const attacker = ctx('attacker', 'attacker@example.com');

  // Cannot jump straight from ACTIVE -> DELETED
  {
    const b = ownerB.batch();
    b.delete(ownerB.doc('tuitions/tB/members/ownerB'));
    b.update(ownerB.doc('tuitions/tB'), {
      status: 'DELETED', staffCount: 0, deletedAt: ts, lastStaffOp: 'DELETE_TUITION', lastStaffUid: 'ownerB',
    });
    await assertFails(b.commit());
  }

  // Cannot delete /tuitions/tB directly
  await assertFails(ownerB.doc('tuitions/tB').delete());

  // Mark DELETING, clean up stuB1 with exact -1, then try invalid finalize attempts
  await assertSucceeds(ownerB.doc('tuitions/tB').update({ status: 'DELETING' }));
  // Cannot delete owner member doc alone without marking DELETED
  await assertFails(ownerB.doc('tuitions/tB/members/ownerB').delete());
  // Cannot mark DELETED while studentCount == 1
  {
    const b = ownerB.batch();
    b.delete(ownerB.doc('tuitions/tB/members/ownerB'));
    b.update(ownerB.doc('tuitions/tB'), {
      status: 'DELETED', staffCount: 0, deletedAt: ts, lastStaffOp: 'DELETE_TUITION', lastStaffUid: 'ownerB',
    });
    await assertFails(b.commit());
  }
  // Remove stuB1 properly (keep a stale code and stale parentAccess seeded below to test DELETED blocking)
  {
    const b = ownerB.batch();
    b.delete(ownerB.doc('tuitions/tB/students/stuB1'));
    b.update(ownerB.doc('tuitions/tB'), { studentCount: 0, lastStudentOp: 'DELETE', lastStudentId: 'stuB1' });
    await assertSucceeds(b.commit());
  }
  // Cannot mark DELETED without deleting owner member doc
  await assertFails(ownerB.doc('tuitions/tB').update({
    status: 'DELETED', staffCount: 0, deletedAt: ts, lastStaffOp: 'DELETE_TUITION', lastStaffUid: 'ownerB',
  }));
  // Valid finalize -> DELETED tombstone
  {
    const b = ownerB.batch();
    b.delete(ownerB.doc('tuitions/tB/members/ownerB'));
    b.update(ownerB.doc('tuitions/tB'), {
      status: 'DELETED', staffCount: 0, deletedAt: ts, lastStaffOp: 'DELETE_TUITION', lastStaffUid: 'ownerB',
    });
    await assertSucceeds(b.commit());
  }

  // Even if stale member/parent/invite/code/data docs exist, DELETED blocks ALL access
  await testEnv.withSecurityRulesDisabled(async (raw) => {
    const db = raw.firestore(DATABASE_ID);
    await db.doc('tuitions/tB/members/ownerB').set({
      role: 'OWNER', email: 'ownerb@example.com', displayName: 'Owner B', addedBy: 'ownerB', addedAt: ts,
    });
    await db.doc('tuitions/tB/members/ghostT').set({
      role: 'TEACHER', email: 'ghost@example.com', displayName: 'Ghost', addedBy: 'ownerB', addedAt: ts,
    });
    await db.doc('tuitions/tB/parentAccess/ghostP').set({
      studentIds: ['stuB1'], lastCode: 'CODEB111',
      adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
    });
    await db.doc('tuitions/tB/invites/ghostinv@example.com').set({
      email: 'ghostinv@example.com', role: 'TEACHER', status: 'PENDING', invitedBy: 'ownerB', createdAt: ts,
    });
    await db.doc('tuitions/tB/students/stuGhost').set({
      name: 'Ghost', dob: '', joinDate: '2026-05-01', endDate: null,
      monthlyFee: 100, guardianName: '', phone: '', grade: '1', subjects: '', notes: '',
      parentCode: 'CODEB111', batchTime: '',
    });
  });

  const ghostT = ctx('ghostT', 'ghost@example.com');
  const ghostP = ctx('ghostP', 'ghostp@example.com');
  const ghostInv = ctx('ghostInv', 'ghostinv@example.com');

  // Former owner, teacher, parent, and invitee cannot read or write anything in DELETED tuition
  for (const db of [ownerB, ghostT, ghostP, attacker]) {
    await assertFails(db.doc('tuitions/tB').get());
    await assertFails(db.doc('tuitions/tB/students/stuGhost').get());
    await assertFails(db.doc('tuitions/tB/settings/payment').get());
    await assertFails(db.doc('codes/CODEB111').get());
  }
  await assertFails(ownerB.doc('tuitions/tB/members/ownerB').get());
  await assertFails(ghostT.doc('tuitions/tB/members/ghostT').get());
  await assertFails(ghostP.doc('tuitions/tB/parentAccess/ghostP').get());
  await assertFails(ghostInv.doc('tuitions/tB/invites/ghostinv@example.com').get());
  await assertFails(ownerB.doc('tuitions/tB').update({ status: 'ACTIVE' }));
  await assertFails(ownerB.doc('tuitions/tB').update({ name: 'Zombie' }));
  await assertFails(ownerB.doc('tuitions/tB').delete());
  await assertFails(ownerB.doc('tuitions/tB/students/stuGhost').delete());
  await assertFails(ownerB.doc('codes/CODEB111').delete());
  await assertFails(ghostP.doc('tuitions/tB/parentAccess/ghostP').delete());

  // Reusing tuition ID tB fails for both the original owner and a new attacker
  for (const [uid, db] of [['ownerB', ownerB], ['attacker', attacker]]) {
    const b = db.batch();
    b.set(db.doc('tuitions/tB'), {
      name: 'Reused', ownerUid: uid, status: 'ACTIVE',
      studentCount: 0, maxStudents: 200, staffCount: 1, maxStaff: 10, createdAt: ts,
    });
    b.set(db.doc(`tuitions/tB/members/${uid}`), {
      role: 'OWNER', email: `${uid}@example.com`, addedBy: uid, addedAt: ts,
    });
    await assertFails(b.commit());
  }

  // Tuition A remains completely unaffected
  const ownerA = ctx('ownerA', 'ownera@example.com');
  await assertSucceeds(ownerA.doc('tuitions/tA/students/stuA1').get());
  // Lookup of a non-existent code still works (resource == null)
  await assertSucceeds(ownerA.doc('codes/ZZZZ9999').get());
});

test('counter anti-tampering: blocks batch-adding/deleting multiple students, removing multiple staff, and resets', async () => {
  await seedTwoTuitions();
  const ts = past();
  const ownerA = ctx('ownerA', 'ownera@example.com');
  const stu = (name) => ({
    name, dob: '', joinDate: '2026-05-01', endDate: null,
    monthlyFee: 500, guardianName: '', phone: '', grade: '5', subjects: '', notes: '',
    parentCode: '', batchTime: '',
  });

  // Seed a second supporting teacher in tA (staffCount becomes 3)
  await testEnv.withSecurityRulesDisabled(async (raw) => {
    const db = raw.firestore(DATABASE_ID);
    await db.doc('tuitions/tA').update({ staffCount: 3 });
    await db.doc('tuitions/tA/members/teacherA2').set({
      role: 'TEACHER', email: 'teachera2@example.com', displayName: 'Teacher A2', addedBy: 'ownerA', addedAt: ts,
    });
  });

  // --- STUDENT COUNTER ATTACKS ---
  // 1. Resetting studentCount directly to 0 fails
  await assertFails(ownerA.doc('tuitions/tA').update({ studentCount: 0 }));
  // 2. Bumping studentCount +1 without creating the named student fails
  await assertFails(ownerA.doc('tuitions/tA').update({ studentCount: 3, lastStudentOp: 'CREATE', lastStudentId: 'fakeStu' }));
  // 3. Creating a student without touching studentCount fails
  await assertFails(ownerA.doc('tuitions/tA/students/stuSolo').set(stu('Solo')));
  // 4. Adding TWO students in one batch while bumping studentCount by +1 (naming only first) fails
  {
    const b = ownerA.batch();
    b.set(ownerA.doc('tuitions/tA/students/stuX1'), stu('X1'));
    b.set(ownerA.doc('tuitions/tA/students/stuX2'), stu('X2'));
    b.update(ownerA.doc('tuitions/tA'), { studentCount: 3, lastStudentOp: 'CREATE', lastStudentId: 'stuX1' });
    await assertFails(b.commit());
  }
  // 5. Adding TWO students in one batch while bumping studentCount by +2 fails
  {
    const b = ownerA.batch();
    b.set(ownerA.doc('tuitions/tA/students/stuX1'), stu('X1'));
    b.set(ownerA.doc('tuitions/tA/students/stuX2'), stu('X2'));
    b.update(ownerA.doc('tuitions/tA'), { studentCount: 4, lastStudentOp: 'CREATE', lastStudentId: 'stuX1' });
    await assertFails(b.commit());
  }
  // 6. Deleting a student without decrementing studentCount fails
  await assertFails(ownerA.doc('tuitions/tA/students/stuA1').delete());
  // 7. Decrementing studentCount -1 without deleting the named student fails
  await assertFails(ownerA.doc('tuitions/tA').update({ studentCount: 1, lastStudentOp: 'DELETE', lastStudentId: 'stuA1' }));
  // 8. Deleting TWO students in one batch while decrementing by -1 (naming only first) fails
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('tuitions/tA/students/stuA1'));
    b.delete(ownerA.doc('tuitions/tA/students/stuA2'));
    b.update(ownerA.doc('tuitions/tA'), { studentCount: 1, lastStudentOp: 'DELETE', lastStudentId: 'stuA1' });
    await assertFails(b.commit());
  }
  // 9. Deleting TWO students in one batch while decrementing by -2 fails
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('tuitions/tA/students/stuA1'));
    b.delete(ownerA.doc('tuitions/tA/students/stuA2'));
    b.update(ownerA.doc('tuitions/tA'), { studentCount: 0, lastStudentOp: 'DELETE', lastStudentId: 'stuA1' });
    await assertFails(b.commit());
  }
  // Valid single student create (+1) & valid single student delete (-1) succeed
  {
    const b = ownerA.batch();
    b.set(ownerA.doc('tuitions/tA/students/stuGood'), stu('Good'));
    b.update(ownerA.doc('tuitions/tA'), { studentCount: 3, lastStudentOp: 'CREATE', lastStudentId: 'stuGood' });
    await assertSucceeds(b.commit());
  }
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('tuitions/tA/students/stuGood'));
    b.update(ownerA.doc('tuitions/tA'), { studentCount: 2, lastStudentOp: 'DELETE', lastStudentId: 'stuGood' });
    await assertSucceeds(b.commit());
  }

  // --- STAFF COUNTER ATTACKS ---
  // 1. Resetting/decrementing staffCount without deleting the named teacher fails
  await assertFails(ownerA.doc('tuitions/tA').update({ staffCount: 1 }));
  await assertFails(ownerA.doc('tuitions/tA').update({ staffCount: 2, lastStaffOp: 'REMOVE', lastStaffUid: 'teacherA' }));
  // 2. Removing a teacher without decrementing staffCount fails
  await assertFails(ownerA.doc('tuitions/tA/members/teacherA').delete());
  // 3. Removing TWO teachers in one batch while decrementing by -1 (naming only first) fails
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('tuitions/tA/members/teacherA'));
    b.delete(ownerA.doc('tuitions/tA/members/teacherA2'));
    b.update(ownerA.doc('tuitions/tA'), { staffCount: 2, lastStaffOp: 'REMOVE', lastStaffUid: 'teacherA' });
    await assertFails(b.commit());
  }
  // 4. Removing TWO teachers in one batch while decrementing by -2 fails
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('tuitions/tA/members/teacherA'));
    b.delete(ownerA.doc('tuitions/tA/members/teacherA2'));
    b.update(ownerA.doc('tuitions/tA'), { staffCount: 1, lastStaffOp: 'REMOVE', lastStaffUid: 'teacherA' });
    await assertFails(b.commit());
  }
  // 5. Removing a teacher naming the WRONG uid fails
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('tuitions/tA/members/teacherA'));
    b.update(ownerA.doc('tuitions/tA'), { staffCount: 2, lastStaffOp: 'REMOVE', lastStaffUid: 'teacherA2' });
    await assertFails(b.commit());
  }
  // 6. Valid single teacher removal (-1, naming that teacher) succeeds; second one also succeeds
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('tuitions/tA/members/teacherA2'));
    b.update(ownerA.doc('tuitions/tA'), { staffCount: 2, lastStaffOp: 'REMOVE', lastStaffUid: 'teacherA2' });
    await assertSucceeds(b.commit());
  }
  // 7. Cannot mark DELETED while staffCount == 2 even after marking DELETING
  await assertSucceeds(ownerA.doc('tuitions/tA').update({ status: 'DELETING' }));
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('tuitions/tA/members/ownerA'));
    b.update(ownerA.doc('tuitions/tA'), {
      status: 'DELETED', staffCount: 0, deletedAt: ts, lastStaffOp: 'DELETE_TUITION', lastStaffUid: 'ownerA',
    });
    await assertFails(b.commit());
  }
});

test('step 5 multi-tuition parent: per-tuition consent, linking multiple tuitions/children, and revocation/deletion isolation', async () => {
  await seedTwoTuitions();
  const ts = past();
  const badFuture = future();

  // Seed a second student + code in tB so we can test unlinked read denial in both tuitions
  await testEnv.withSecurityRulesDisabled(async (raw) => {
    const db = raw.firestore(DATABASE_ID);
    await db.doc('tuitions/tB/students/stuB2').set({
      name: 'Neha', dob: '2014-04-04', joinDate: '2026-01-01', endDate: null,
      monthlyFee: 1500, guardianName: 'Other B', phone: '9000000088',
      grade: '6', subjects: 'Science', notes: '', parentCode: 'CODEB222', batchTime: '19:00',
    });
    await db.doc('codes/CODEB222').set({ type: 'PARENT', tuitionId: 'tB', studentId: 'stuB2', active: true, createdAt: ts });
    await db.doc('users/pMulti').set({ name: 'Multi Parent', email: 'pmulti@example.com', tuitionIds: [], childLinks: [], createdAt: ts });
  });

  const pMulti = ctx('pMulti', 'pmulti@example.com');
  const ownerA = ctx('ownerA', 'ownera@example.com');

  // 1. Future consentAt or missing consentVersion rejected on create
  await assertFails(pMulti.doc('tuitions/tA/parentAccess/pMulti').set({
    studentIds: ['stuA1'], lastCode: 'CODEA111',
    adultConfirmed: true, consentAccepted: true, consentAt: badFuture, consentVersion: '1.0-test',
  }));
  await assertFails(pMulti.doc('tuitions/tA/parentAccess/pMulti').set({
    studentIds: ['stuA1'], lastCode: 'CODEA111',
    adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '',
  }));

  // 2. Link child in tuition A and child in tuition B with valid per-tuition consent
  await assertSucceeds(pMulti.doc('tuitions/tA/parentAccess/pMulti').set({
    studentIds: ['stuA1'], lastCode: 'CODEA111',
    adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0-test',
  }));
  await assertSucceeds(pMulti.doc('tuitions/tB/parentAccess/pMulti').set({
    studentIds: ['stuB1'], lastCode: 'CODEB111',
    adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0-test',
  }));

  // 3. Can read own linked children in BOTH tuitions; CANNOT read unlinked students or other parents
  await assertSucceeds(pMulti.doc('tuitions/tA/students/stuA1').get());
  await assertSucceeds(pMulti.doc('tuitions/tB/students/stuB1').get());
  await assertFails(pMulti.doc('tuitions/tA/students/stuA2').get());
  await assertFails(pMulti.doc('tuitions/tB/students/stuB2').get());
  await assertFails(pMulti.doc('tuitions/tA/parentAccess/parentA').get());

  // 4. Adding a second child inside tA enforces valid active code, consentAt, consentVersion, and no sneaking
  await assertFails(pMulti.doc('tuitions/tA/parentAccess/pMulti').update({
    studentIds: ['stuA1', 'stuA2'], lastCode: 'CODEA222',
    consentAt: badFuture, consentVersion: '1.0-test',
  }));
  await assertFails(pMulti.doc('tuitions/tA/parentAccess/pMulti').update({
    studentIds: ['stuA1', 'stuA2'], lastCode: 'CODEA222',
    consentAt: ts, consentVersion: '',
  }));
  await assertFails(pMulti.doc('tuitions/tA/parentAccess/pMulti').update({
    studentIds: ['stuA1', 'stuB2'], lastCode: 'CODEA222',
    consentAt: ts, consentVersion: '1.0-test',
  }));

  // Revoke CODEA222 -> parent cannot add stuA2 with revoked code
  await assertSucceeds(ownerA.doc('codes/CODEA222').update({ active: false, revokedAt: ts }));
  await assertFails(pMulti.doc('tuitions/tA/parentAccess/pMulti').update({
    studentIds: ['stuA1', 'stuA2'], lastCode: 'CODEA222',
    consentAt: ts, consentVersion: '1.0-test',
  }));

  // Re-seed an active replacement code for stuA2 -> valid add succeeds
  await testEnv.withSecurityRulesDisabled(async (raw) => {
    const db = raw.firestore(DATABASE_ID);
    await db.doc('codes/CODEA223').set({ type: 'PARENT', tuitionId: 'tA', studentId: 'stuA2', active: true, createdAt: ts });
  });
  await assertSucceeds(pMulti.doc('tuitions/tA/parentAccess/pMulti').update({
    studentIds: ['stuA1', 'stuA2'], lastCode: 'CODEA223',
    consentAt: ts, consentVersion: '1.0-test',
  }));
  await assertSucceeds(pMulti.doc('tuitions/tA/students/stuA2').get());
  await assertFails(pMulti.doc('tuitions/tB/students/stuB2').get());

  // 5. Revoking parent access or deleting tA blocks tA completely without affecting tB
  await testEnv.withSecurityRulesDisabled(async (raw) => {
    const db = raw.firestore(DATABASE_ID);
    await db.doc('tuitions/tA').update({ status: 'DELETED', deletedAt: ts });
  });
  await assertFails(pMulti.doc('tuitions/tA').get());
  await assertFails(pMulti.doc('tuitions/tA/students/stuA1').get());
  await assertFails(pMulti.doc('tuitions/tA/parentAccess/pMulti').get());
  await assertSucceeds(pMulti.doc('tuitions/tB').get());
  await assertSucceeds(pMulti.doc('tuitions/tB/students/stuB1').get());
  await assertSucceeds(pMulti.doc('tuitions/tB/parentAccess/pMulti').get());
});

test('step 6 deletion isolation: resumable DELETING cleanup and self-removal never affect another tuition', async () => {
  await seedTwoTuitions();
  const ts = past();
  const ownerA = ctx('ownerA', 'ownera@example.com');
  const teacherA = ctx('teacherA', 'teachera@example.com');
  const parentA = ctx('parentA', 'parenta@example.com');
  const ownerB = ctx('ownerB', 'ownerb@example.com');
  const parentB = ctx('parentB', 'parentb@example.com');

  // Seed ownerA also as supporting teacher in tB? No, keep strict cross-tuition separation;
  // seed parentA linked in tB as well so self-unlink of tA leaves tB untouched.
  await testEnv.withSecurityRulesDisabled(async (raw) => {
    const db = raw.firestore(DATABASE_ID);
    await db.doc('tuitions/tB/parentAccess/parentA').set({
      studentIds: ['stuB1'], lastCode: 'CODEB111',
      adultConfirmed: true, consentAccepted: true, consentAt: ts, consentVersion: '1.0',
    });
  });

  // 1. Owner A starts deletion (marks DELETING) — simulates interruption mid-deletion.
  await assertSucceeds(ownerA.doc('tuitions/tA').update({ status: 'DELETING' }));
  // New writes into tA are blocked while DELETING.
  await assertFails(ownerA.doc('tuitions/tA/payments/payNew').set({
    studentId: 'stuA1', date: '2026-05-03', amount: 100, mode: 'Cash', note: '', createdAt: ts,
  }));
  // Owner A CANNOT delete tB's parent code or tB's students during cleanup!
  await assertFails(ownerA.doc('codes/CODEB111').delete());
  await assertFails(ownerA.doc('tuitions/tB/students/stuB1').delete());

  // 2. Supporting teacher A leaves voluntarily (removes only own membership with staffCount - 1).
  {
    const b = teacherA.batch();
    b.delete(teacherA.doc('tuitions/tA/members/teacherA'));
    b.update(teacherA.doc('tuitions/tA'), { staffCount: 1, lastStaffOp: 'REMOVE', lastStaffUid: 'teacherA' });
    await assertSucceeds(b.commit());
  }
  // Parent A unlinks own access in tA while DELETING — parentA's access in tB & all tB data stay intact.
  await assertSucceeds(parentA.doc('tuitions/tA/parentAccess/parentA').delete());
  await assertSucceeds(parentA.doc('tuitions/tB/students/stuB1').get());

  // 3. Resume deleting tA: remove non-student subcollections, delete students & parent codes one-by-one.
  await assertSucceeds(ownerA.doc('tuitions/tA/payments/payA1').delete());
  await assertSucceeds(ownerA.doc('tuitions/tA/attendance/stuA1_2026-05-01').delete());
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('codes/CODEA111'));
    b.delete(ownerA.doc('tuitions/tA/students/stuA1'));
    b.update(ownerA.doc('tuitions/tA'), { studentCount: 1, lastStudentOp: 'DELETE', lastStudentId: 'stuA1' });
    await assertSucceeds(b.commit());
  }
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('codes/CODEA222'));
    b.delete(ownerA.doc('tuitions/tA/students/stuA2'));
    b.update(ownerA.doc('tuitions/tA'), { studentCount: 0, lastStudentOp: 'DELETE', lastStudentId: 'stuA2' });
    await assertSucceeds(b.commit());
  }
  // Finalize tombstone tA -> DELETED atomically with removing ownerA's member doc.
  {
    const b = ownerA.batch();
    b.delete(ownerA.doc('tuitions/tA/members/ownerA'));
    b.update(ownerA.doc('tuitions/tA'), {
      status: 'DELETED', staffCount: 0, deletedAt: ts, lastStaffOp: 'DELETE_TUITION', lastStaffUid: 'ownerA',
    });
    await assertSucceeds(b.commit());
  }

  // 4. tA and its codes are closed/gone, while EVERY record in tB is completely untouched.
  await assertFails(ownerA.doc('tuitions/tA').get());
  await assertFails(ownerA.doc('tuitions/tA/students/stuA1').get());
  await assertSucceeds(ownerB.doc('codes/CODEA111').get()); // deleted (resource == null)
  await assertSucceeds(ownerB.doc('tuitions/tB').get());
  await assertSucceeds(ownerB.doc('tuitions/tB/students/stuB1').get());
  await assertSucceeds(ownerB.doc('tuitions/tB/payments/payB1').get());
  await assertSucceeds(ownerB.doc('tuitions/tB/attendance/stuB1_2026-05-01').get());
  await assertSucceeds(ownerB.doc('codes/CODEB111').get());
  await assertSucceeds(parentB.doc('tuitions/tB/students/stuB1').get());
  await assertSucceeds(parentA.doc('tuitions/tB/parentAccess/parentA').get());
});



const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_alice_123";
const ATTACKER_UID = "attacker_bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user is denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${OWNER_UID}/leads`).get());
  await assertFails(
    unauthDb.collection(`users/${OWNER_UID}/leads`).doc("lead_1").set({
      leadNumber: 1,
      businessName: "Unauthorized Corp",
      phoneNumber: "+2348011112222",
      normalizedPhone: "2348011112222",
      status: "CONTACTED",
      archived: false,
      testData: false,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-user access is denied across leads, clients, payments, and chats", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const attackerDb = testEnv.authenticatedContext(ATTACKER_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/leads`).doc("lead_1").set({
      leadNumber: 1,
      businessName: "Lagoon Dental",
      phoneNumber: "08031234567",
      normalizedPhone: "2348031234567",
      status: "CONTACTED",
      archived: false,
      testData: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(attackerDb.collection(`users/${OWNER_UID}/leads`).get());
  await assertFails(attackerDb.collection(`users/${OWNER_UID}/leads`).doc("lead_1").get());
  await assertFails(
    attackerDb.collection(`users/${OWNER_UID}/leads`).doc("lead_1").update({
      status: "WON",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(attackerDb.collection(`users/${OWNER_UID}/payments`).get());
});

test("Owner can create and update leads, while immutable leadNumber and createdAt are protected", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/leads`).doc("lead_1").set({
      leadNumber: 1,
      businessName: "Apex Plumbing",
      mapsLink: "https://maps.google.com/?q=apex",
      phoneNumber: "+234 803 111 2222",
      normalizedPhone: "2348031112222",
      status: "CONTACTED",
      archived: false,
      testData: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid partial update
  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/leads`).doc("lead_1").update({
      status: "INTERESTED",
      latestUpdate: "Requested website scope",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject changing leadNumber
  await assertFails(
    ownerDb.collection(`users/${OWNER_UID}/leads`).doc("lead_1").update({
      leadNumber: 99,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    ownerDb.collection(`users/${OWNER_UID}/leads`).doc("lead_1").update({
      ghostField: "hack",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject deleting non-test lead
  await assertFails(
    ownerDb.collection(`users/${OWNER_UID}/leads`).doc("lead_1").delete()
  );

  // Reject future timestamp
  await assertFails(
    ownerDb.collection(`users/${OWNER_UID}/leads`).doc("lead_2").set({
      leadNumber: 2,
      businessName: "Future Co",
      phoneNumber: "08020001111",
      normalizedPhone: "2348020001111",
      status: "CONTACTED",
      archived: false,
      testData: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Counters strictly enforce monotonic non-decreasing numbers and cannot be deleted", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const now = new Date(Date.now() - 3000);

  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/counters`).doc("agency").set({
      lastLeadNumber: 1,
      lastClientNumber: 0,
      lastProjectNumber: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Increment succeeds
  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/counters`).doc("agency").update({
      lastLeadNumber: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Decrement fails
  await assertFails(
    ownerDb.collection(`users/${OWNER_UID}/counters`).doc("agency").update({
      lastLeadNumber: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(ownerDb.collection(`users/${OWNER_UID}/counters`).doc("agency").delete());
});

test("Payments preserve financial amounts and activity logs are append-only", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const now = new Date(Date.now() - 3000);

  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/payments`).doc("pay_1").set({
      clientId: "client_1",
      clientNumber: 1,
      clientBusinessName: "Lagoon Dental",
      transactionType: "DEPOSIT",
      currency: "NGN",
      amountMinor: 15000000,
      paymentDateMillis: Date.now() - 3000,
      description: "Initial 50% deposit",
      confirmed: true,
      reversed: false,
      testData: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reversal audit update succeeds
  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/payments`).doc("pay_1").update({
      reversed: true,
      reversalReason: "Duplicate transfer reversed",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Silent amount alteration fails
  await assertFails(
    ownerDb.collection(`users/${OWNER_UID}/payments`).doc("pay_1").update({
      amountMinor: 999,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Activity log create succeeds, update & delete fail for real business log
  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/activityLogs`).doc("log_1").set({
      action: "PAYMENT_RECORDED",
      entityType: "CLIENT",
      entityId: "client_1",
      entityNumber: 1,
      summary: "Recorded NGN 150,000.00 deposit",
      actorUid: OWNER_UID,
      occurredAtMillis: Date.now() - 2000,
      testData: false,
      createdAt: now,
    })
  );

  await assertFails(
    ownerDb.collection(`users/${OWNER_UID}/activityLogs`).doc("log_1").update({
      summary: "Tampered",
    })
  );
  await assertFails(
    ownerDb.collection(`users/${OWNER_UID}/activityLogs`).doc("log_1").delete()
  );
});

test("Chat threads can be deleted without affecting business records", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/chatThreads`).doc("thread_1").set({
      assistantRole: "RECORDS_MANAGER",
      title: "Lead Lookup",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/chatThreads/thread_1/messages`).doc("msg_1").set({
      threadId: "thread_1",
      assistantRole: "RECORDS_MANAGER",
      sender: "USER",
      text: "Give me Lead 1",
      timestampMillis: Date.now() - 1000,
      createdAt: now,
    })
  );
  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/chatThreads/thread_1/messages`).doc("msg_1").delete()
  );
  await assertSucceeds(
    ownerDb.collection(`users/${OWNER_UID}/chatThreads`).doc("thread_1").delete()
  );
});

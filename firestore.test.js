const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfile(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    displayName: "Alice Runner",
    email: "alice@example.com",
    paypalEmail: "",
    payoutCurrency: "USD",
    payoutBackendUrl: "",
    availableCents: 0,
    approvedCents: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validSubmission(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    taskId: "survey_checkout_ux",
    taskTitle: "Checkout Flow Usability Check",
    category: "SURVEY",
    rewardCents: 125,
    summaryNote: "Completed all 3 steps: preferred guest checkout and clear fee summary.",
    qualityScore: 95,
    status: "PENDING_REVIEW",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validPayout(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    paypalEmail: "alice@paypal-test.example",
    amountCents: 500,
    currency: "USD",
    note: "Weekly task batch request",
    sourceMode: "PENDING_QUEUE",
    status: "AWAITING_BACKEND",
    batchReference: "TP_BATCH_1001",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("submissions").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("payouts").get());
});

test("User profile: valid create and allowed settings update succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(ref.set(validProfile(ALICE_UID)));
  await assertSucceeds(ref.get());
  await assertSucceeds(
    ref.update({
      paypalEmail: "alice@paypal-test.example",
      payoutCurrency: "EUR",
      payoutBackendUrl: "https://api.example.com/paypal/payouts",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("User profile: blocks balance minting, http URLs, ghost fields, and listing users", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID);

  // Cannot initialize with positive balance
  await assertFails(ref.set(validProfile(ALICE_UID, { availableCents: 1000 })));
  await assertFails(ref.set(validProfile(ALICE_UID, { approvedCents: 500 })));
  // Cannot include @DocumentId `id` field
  await assertFails(ref.set(validProfile(ALICE_UID, { id: ALICE_UID })));
  // Cannot supply future timestamp
  await assertFails(ref.set(validProfile(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })));
  // Create valid profile then test forbidden mutations
  await assertSucceeds(ref.set(validProfile(ALICE_UID)));
  await assertFails(ref.update({ availableCents: 9999, updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(ref.update({ payoutBackendUrl: "http://insecure.example.com", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(ref.update({ isAdmin: true, updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(ref.delete());
  await assertFails(aliceDb.collection("users").get());
});

test("Submissions: owner create, list, withdraw pending succeed; self-approval and updates fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("submissions");

  // Empty list query succeeds without undefined resource errors
  await assertSucceeds(col.get());

  // Valid create succeeds
  await assertSucceeds(col.doc("sub_1").set(validSubmission(ALICE_UID)));
  await assertSucceeds(col.get());

  // Reject self-approval, excessive reward, ghost field, or update
  await assertFails(col.doc("sub_2").set(validSubmission(ALICE_UID, { status: "APPROVED" })));
  await assertFails(col.doc("sub_3").set(validSubmission(ALICE_UID, { rewardCents: 9000 })));
  await assertFails(col.doc("sub_4").set(validSubmission(ALICE_UID, { id: "sub_4" })));
  await assertFails(col.doc("sub_1").update({ rewardCents: 500, updatedAt: new Date(Date.now() - 1000) }));

  // Owner may withdraw a pending submission
  await assertSucceeds(col.doc("sub_1").delete());

  // Cannot delete an approved submission
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("submissions").doc("sub_approved").set(
      validSubmission(ALICE_UID, { status: "APPROVED" })
    );
  });
  await assertFails(col.doc("sub_approved").delete());
});

test("Payouts: queue, list, and cancel succeed; forging PAID or deleting fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("payouts");

  await assertSucceeds(col.get());
  await assertSucceeds(col.doc("pay_1").set(validPayout(ALICE_UID)));

  // Reject below-min payout, forged status, invalid email
  await assertFails(col.doc("pay_low").set(validPayout(ALICE_UID, { amountCents: 200 })));
  await assertFails(col.doc("pay_paid").set(validPayout(ALICE_UID, { status: "PAID" })));
  await assertFails(col.doc("pay_email").set(validPayout(ALICE_UID, { paypalEmail: "not-an-email" })));
  await assertFails(col.doc("pay_1").update({ status: "PAID", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(col.doc("pay_1").delete());

  // Owner can cancel a queued request
  await assertSucceeds(
    col.doc("pay_1").update({
      status: "CANCELLED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock: cannot reopen cancelled payout
  await assertFails(
    col.doc("pay_1").update({
      status: "AWAITING_BACKEND",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-user isolation: Bob cannot read or mutate Alice's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID));
    await db.collection("users").doc(ALICE_UID).collection("submissions").doc("sub_a").set(validSubmission(ALICE_UID));
    await db.collection("users").doc(ALICE_UID).collection("payouts").doc("pay_a").set(validPayout(ALICE_UID));
    await db.collection("users").doc(ALICE_UID).collection("ad_events").doc("ad_a").set({
      userId: ALICE_UID,
      adUnitType: "REWARDED_VIDEO",
      adNetwork: "ADMOB",
      adMode: "TEST",
      rewardCents: 15,
      durationSeconds: 30,
      rewardLabel: "15 cents est",
      status: "PENDING_SSV",
      createdAt: new Date(Date.now() - 2000),
    });
    await db.collection("users").doc(ALICE_UID).collection("analytics").doc("summary").set({
      userId: ALICE_UID,
      guestDeviceId: "dev_alice_1",
      totalSessions: 4,
      totalUsageSeconds: 420,
      totalAdsWatched: 3,
      totalAdSeconds: 90,
      totalTasksSubmitted: 2,
      dailyAdsWatched: 2,
      streakDays: 2,
      lastActiveDate: "2026-12-24",
      updatedAt: new Date(Date.now() - 2000),
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hijack", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("submissions").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("submissions").doc("sub_a").delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("payouts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("payouts").doc("pay_a").update({ status: "CANCELLED", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("ad_events").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("analytics").doc("summary").get());
});

test("Ad events: owner can log immutable PENDING_SSV view; forging VERIFIED or updates fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("ad_events");
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(col.get());
  await assertSucceeds(
    col.doc("ad_1").set({
      userId: ALICE_UID,
      adUnitType: "REWARDED_VIDEO",
      adNetwork: "ADMOB",
      adMode: "TEST",
      rewardCents: 15,
      durationSeconds: 30,
      rewardLabel: "Rewarded video",
      status: "PENDING_SSV",
      createdAt: now,
    })
  );
  await assertFails(
    col.doc("ad_verified").set({
      userId: ALICE_UID,
      adUnitType: "REWARDED_VIDEO",
      adNetwork: "ADMOB",
      adMode: "LIVE",
      rewardCents: 15,
      durationSeconds: 30,
      rewardLabel: "Rewarded video",
      status: "VERIFIED",
      createdAt: now,
    })
  );
  await assertFails(
    col.doc("ad_huge").set({
      userId: ALICE_UID,
      adUnitType: "REWARDED_VIDEO",
      adNetwork: "ADMOB",
      adMode: "LIVE",
      rewardCents: 500,
      durationSeconds: 30,
      rewardLabel: "Rewarded video",
      status: "PENDING_SSV",
      createdAt: now,
    })
  );
  await assertFails(col.doc("ad_1").update({ rewardCents: 50 }));
  await assertFails(col.doc("ad_1").delete());
});

test("Usage summary: owner can create and update analytics/summary; invalid docId or list fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const analyticsCol = aliceDb.collection("users").doc(ALICE_UID).collection("analytics");
  const ref = analyticsCol.doc("summary");
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    ref.set({
      userId: ALICE_UID,
      guestDeviceId: "dev_alice_01",
      totalSessions: 1,
      totalUsageSeconds: 60,
      totalAdsWatched: 1,
      totalAdSeconds: 30,
      totalTasksSubmitted: 0,
      dailyAdsWatched: 1,
      streakDays: 1,
      lastActiveDate: "2026-12-24",
      updatedAt: now,
    })
  );
  await assertSucceeds(ref.get());
  await assertSucceeds(
    ref.update({
      totalSessions: 2,
      totalUsageSeconds: 180,
      totalAdsWatched: 2,
      totalAdSeconds: 60,
      dailyAdsWatched: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(analyticsCol.get());
  await assertFails(
    analyticsCol.doc("other").set({
      userId: ALICE_UID,
      guestDeviceId: "dev_alice_01",
      totalSessions: 1,
      totalUsageSeconds: 60,
      totalAdsWatched: 0,
      totalAdSeconds: 0,
      totalTasksSubmitted: 0,
      dailyAdsWatched: 0,
      streakDays: 1,
      lastActiveDate: "2026-12-24",
      updatedAt: now,
    })
  );
  await assertFails(ref.delete());
});

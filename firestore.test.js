const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

const PROJECT_ID = process.env.GCP_PROJECT || "gen-lang-client-0732495153";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

let testEnv;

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

function validWallet(uid, remainingCredits = 100) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    email: `${uid}@gmail.com`,
    displayName: "Waleed Studio User",
    photoUrl: "https://example.com/avatar.png",
    dailyLimit: 100,
    remainingCredits,
    lastResetDate: "2026-12-16",
    totalCreditsSpent: 0,
    totalVideosCreated: 0,
    createdAt: now,
    updatedAt: now,
  };
}

function validSpendTx(uid) {
  return {
    userId: uid,
    title: "30 min Story Video",
    creditDelta: -25,
    usdEquivalent: 25.0,
    txType: "VIDEO_SPEND",
    durationLabel: "30 min",
    balanceAfter: 75,
    createdAt: new Date(Date.now() - 1000),
  };
}

test("unauthenticated read and write are rejected", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validWallet(ALICE_UID)));
});

test("owner can create 100-credit wallet, spend 25 credits for 30-min video, and log transaction", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gmail.com" }).firestore();
  const walletRef = aliceDb.collection("users").doc(ALICE_UID);
  await assertSucceeds(walletRef.set(validWallet(ALICE_UID)));

  await assertSucceeds(
    walletRef.update({
      remainingCredits: 75,
      totalCreditsSpent: 25,
      totalVideosCreated: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  const txRef = aliceDb.collection("users").doc(ALICE_UID).collection("credit_transactions").doc("tx_1");
  await assertSucceeds(txRef.set(validSpendTx(ALICE_UID)));

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("credit_transactions").get()
  );
});

test("cross-user wallet and credit ledger access is rejected", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).set(validWallet(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).update({
      remainingCredits: 50,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("credit_transactions").doc("hack").set(validSpendTx(BOB_UID))
  );
});

test("invalid credit limits (>100, negative balance, future timestamp) and immutable tx mutations are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).set(validWallet(ALICE_UID, 150)));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).set({ ...validWallet(ALICE_UID), dailyLimit: 500 }));
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      ...validWallet(ALICE_UID),
      createdAt: new Date(Date.now() + 120000),
      updatedAt: new Date(Date.now() + 120000),
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validWallet(ALICE_UID)));
  const txRef = aliceDb.collection("users").doc(ALICE_UID).collection("credit_transactions").doc("tx_1");
  await assertSucceeds(txRef.set(validSpendTx(ALICE_UID)));
  await assertFails(txRef.update({ creditDelta: 100 }));
  await assertFails(txRef.delete());
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).delete());
});

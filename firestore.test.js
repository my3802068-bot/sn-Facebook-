const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";
const ADMIN_UID = "shakib_admin_007";
const ADMIN_EMAIL = "sh791969@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated requests are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("device_keys").doc("ELITE-1111-2222").get());
  await assertFails(unauthDb.collection("device_keys").get());
  await assertFails(
    unauthDb.collection("device_keys").doc("ELITE-1111-2222").set({
      deviceKey: "ELITE-1111-2222",
      ownerUid: ALICE_UID,
      ownerEmail: "alice@example.com",
      deviceName: "Pixel 8",
      status: "pending",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("sms_history").get()
  );
  await assertFails(unauthDb.collection("admins").doc(ADMIN_UID).get());
});

test("Regular user can register pending device key and query own keys, but cannot self-approve or inject ghost fields", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, {
      email: "alice@example.com",
      email_verified: true,
    })
    .firestore();
  const past = new Date(Date.now() - 5000);
  const keyId = "ELITE-AAAA-BBBB-CCCC";

  // Pre-registration get() on non-existent doc must succeed so app can check & create key
  await assertSucceeds(aliceDb.collection("device_keys").doc(keyId).get());

  // Valid Kotlin-mirrored create payload (no `id` field, no `approvedBy`)
  await assertSucceeds(
    aliceDb.collection("device_keys").doc(keyId).set({
      deviceKey: keyId,
      ownerUid: ALICE_UID,
      ownerEmail: "alice@example.com",
      deviceName: "Samsung Galaxy A54",
      status: "pending",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Scoped query & direct get succeed
  await assertSucceeds(aliceDb.collection("device_keys").doc(keyId).get());
  await assertSucceeds(
    aliceDb.collection("device_keys").where("ownerUid", "==", ALICE_UID).get()
  );

  // Unfiltered list on top-level collection fails
  await assertFails(aliceDb.collection("device_keys").get());

  // User CANNOT self-approve on update
  await assertFails(
    aliceDb.collection("device_keys").doc(keyId).update({
      status: "approved",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // User CANNOT self-approve on create
  await assertFails(
    aliceDb.collection("device_keys").doc("ELITE-SELF-APPR").set({
      deviceKey: "ELITE-SELF-APPR",
      ownerUid: ALICE_UID,
      ownerEmail: "alice@example.com",
      deviceName: "Pixel",
      status: "approved",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Shadow update with ghost field fails
  await assertFails(
    aliceDb.collection("device_keys").doc("ELITE-GHOST-1234").set({
      deviceKey: "ELITE-GHOST-1234",
      ownerUid: ALICE_UID,
      ownerEmail: "alice@example.com",
      deviceName: "Pixel",
      status: "pending",
      isVerified: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("device_keys").doc("ELITE-FUTU-1234").set({
      deviceKey: "ELITE-FUTU-1234",
      ownerUid: ALICE_UID,
      ownerEmail: "alice@example.com",
      deviceName: "Pixel",
      status: "pending",
      createdAt: new Date(Date.now() + 120000),
      updatedAt: past,
    })
  );
});

test("Cross-user isolation: Bob cannot read or mutate Alice's device key", async () => {
  const past = new Date(Date.now() - 5000);
  const keyId = "ELITE-ALICE-9999";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("device_keys").doc(keyId).set({
      deviceKey: keyId,
      ownerUid: ALICE_UID,
      ownerEmail: "alice@example.com",
      deviceName: "Redmi Note 13",
      status: "pending",
      createdAt: past,
      updatedAt: past,
    });
  });

  const bobDb = testEnv
    .authenticatedContext(BOB_UID, {
      email: "bob@example.com",
      email_verified: true,
    })
    .firestore();

  await assertFails(bobDb.collection("device_keys").doc(keyId).get());
  await assertFails(
    bobDb.collection("device_keys").where("ownerUid", "==", ALICE_UID).get()
  );
  await assertFails(
    bobDb.collection("device_keys").doc(keyId).update({
      status: "approved",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Email spoofing test: unverified admin email is rejected; verified admin can approve & revoke", async () => {
  const past = new Date(Date.now() - 5000);
  const keyId = "ELITE-USER-7777";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("device_keys").doc(keyId).set({
      deviceKey: keyId,
      ownerUid: ALICE_UID,
      ownerEmail: "alice@example.com",
      deviceName: "Vivo V29",
      status: "pending",
      createdAt: past,
      updatedAt: past,
    });
  });

  // Spoofed admin with email_verified: false MUST fail
  const spoofedAdminDb = testEnv
    .authenticatedContext("attacker_uid", {
      email: ADMIN_EMAIL,
      email_verified: false,
    })
    .firestore();

  await assertFails(spoofedAdminDb.collection("device_keys").get());
  await assertFails(
    spoofedAdminDb.collection("device_keys").doc(keyId).update({
      status: "approved",
      approvedBy: ADMIN_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Real verified admin succeeds
  const realAdminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: ADMIN_EMAIL,
      email_verified: true,
    })
    .firestore();

  // Admin can register self in /admins/{uid}
  await assertSucceeds(
    realAdminDb.collection("admins").doc(ADMIN_UID).set({
      email: ADMIN_EMAIL,
      createdAt: past,
    })
  );

  await assertSucceeds(realAdminDb.collection("device_keys").get());
  await assertSucceeds(
    realAdminDb.collection("device_keys").doc(keyId).update({
      status: "approved",
      approvedBy: ADMIN_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    realAdminDb.collection("device_keys").doc(keyId).update({
      status: "revoked",
      approvedBy: ADMIN_EMAIL,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Admin can pre-approve a fresh key pasted manually
  await assertSucceeds(
    realAdminDb.collection("device_keys").doc("ELITE-MANUAL-8888").set({
      deviceKey: "ELITE-MANUAL-8888",
      ownerUid: "manual_pending_owner",
      ownerEmail: "",
      deviceName: "Manual Key",
      status: "approved",
      approvedBy: ADMIN_EMAIL,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("User-scoped SMS history subcollection supports create, partial OTP update, list, and blocks cross-user access", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, {
      email: "alice@example.com",
      email_verified: true,
    })
    .firestore();
  const bobDb = testEnv
    .authenticatedContext(BOB_UID, {
      email: "bob@example.com",
      email_verified: true,
    })
    .firestore();

  // Empty subcollection list succeeds for owner (does not reference existing())
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sms_history").get()
  );

  const past = new Date(Date.now() - 5000);
  const docRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("sms_history")
    .doc("num_12345");

  await assertSucceeds(
    docRef.set({
      userId: ALICE_UID,
      numberId: 12345,
      fullNumber: "+22501489962",
      range: "22501XXX",
      country: "Ivory Coast",
      serviceName: "Facebook",
      status: "pending",
      otp: "",
      message: "",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Partial update when OTP arrives
  await assertSucceeds(
    docRef.update({
      status: "success",
      otp: "48291",
      message: "FB-48291 is your Facebook confirmation code",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt cannot be mutated
  await assertFails(
    docRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("sms_history").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("sms_history")
      .doc("num_12345")
      .get()
  );
});

const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_uid_1";
const MANAGER_UID = "manager_uid_2";
const CASHIER_UID = "cashier_uid_3";
const SUPERVISOR_UID = "supervisor_uid_4";
const ACCOUNTANT_UID = "accountant_uid_6";
const OUTSIDER_UID = "outsider_uid_5";
const FARM_ID = "farm_mamafarm_1";
const OTHER_FARM_ID = "farm_other_2";
const ALL_MEMBERS = [OWNER_UID, MANAGER_UID, CASHIER_UID, SUPERVISOR_UID, ACCOUNTANT_UID];

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function authCtx(uid, email, emailVerified = true) {
  return testEnv.authenticatedContext(uid, {
    email,
    email_verified: emailVerified,
  });
}

async function seedFarmWithRoles() {
  const ts = pastDate(20000);
  const allMembers = ALL_MEMBERS;
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("farms").doc(FARM_ID).set({
      name: "MamaFarm Nakuru",
      location: "Nakuru County",
      currency: "KES",
      ownerUid: OWNER_UID,
      memberUids: allMembers,
      createdAt: ts,
      updatedAt: ts,
    });
    const members = [
      { uid: OWNER_UID, email: "owner@mamafarm.ke", name: "Mary Wanjiku", role: "owner" },
      { uid: MANAGER_UID, email: "manager@mamafarm.ke", name: "Peter Kamau", role: "manager" },
      { uid: CASHIER_UID, email: "cashier@mamafarm.ke", name: "Grace Achieng", role: "cashier" },
      { uid: SUPERVISOR_UID, email: "sup@mamafarm.ke", name: "John Kiprop", role: "supervisor" },
      { uid: ACCOUNTANT_UID, email: "acct@mamafarm.ke", name: "Faith Njeri", role: "accountant" },
    ];
    for (const m of members) {
      await db.collection("farms").doc(FARM_ID).collection("members").doc(m.uid).set({
        farmId: FARM_ID,
        uid: m.uid,
        email: m.email,
        displayName: m.name,
        role: m.role,
        active: true,
        memberUids: allMembers,
        createdAt: ts,
        updatedAt: ts,
      });
    }
    await db.collection("farms").doc(OTHER_FARM_ID).set({
      name: "Other Farm",
      location: "Eldoret",
      currency: "KES",
      ownerUid: OUTSIDER_UID,
      memberUids: [OUTSIDER_UID],
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("farms").doc(OTHER_FARM_ID).collection("flocks").doc("other_flock").set({
      farmId: OTHER_FARM_ID,
      name: "Other Layers",
      birdType: "layers",
      houseName: "House Z",
      initialCount: 100,
      currentCount: 100,
      totalMortality: 0,
      totalEggsUsable: 0,
      totalEggsRejected: 0,
      totalFeedCostKes: 0,
      acquisitionCostKes: 50000,
      status: "active",
      memberUids: [OUTSIDER_UID],
      createdByUid: OUTSIDER_UID,
      createdAt: ts,
      updatedAt: ts,
    });
  });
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
  await assertFails(unauthDb.collection("users").doc(OWNER_UID).get());
  await assertFails(unauthDb.collection("farms").doc(FARM_ID).get());
  await assertFails(unauthDb.collection("farmInvites").get());
  await assertFails(
    unauthDb.collection("farms").doc(FARM_ID).collection("flocks").get()
  );
});

test("User profile PII is isolated to its owner", async () => {
  const ts = pastDate();
  const ownerDb = authCtx(OWNER_UID, "owner@mamafarm.ke").firestore();
  const outsiderDb = authCtx(OUTSIDER_UID, "outsider@other.ke").firestore();

  await assertSucceeds(
    ownerDb.collection("users").doc(OWNER_UID).set({
      uid: OWNER_UID,
      email: "owner@mamafarm.ke",
      displayName: "Mary Wanjiku",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(outsiderDb.collection("users").doc(OWNER_UID).get());
  await assertFails(
    outsiderDb.collection("users").doc(OWNER_UID).update({
      displayName: "Hacked",
      updatedAt: pastDate(1000),
    })
  );
});

test("Farm bootstrap & verified email invite acceptance prevents privilege escalation", async () => {
  const ts = pastDate();
  const ownerDb = authCtx(OWNER_UID, "owner@mamafarm.ke").firestore();

  // Owner creates farm + owner member in batch
  const batch = ownerDb.batch();
  batch.set(ownerDb.collection("farms").doc(FARM_ID), {
    name: "MamaFarm Nakuru",
    location: "Nakuru",
    currency: "KES",
    ownerUid: OWNER_UID,
    memberUids: [OWNER_UID],
    createdAt: ts,
    updatedAt: ts,
  });
  batch.set(
    ownerDb.collection("farms").doc(FARM_ID).collection("members").doc(OWNER_UID),
    {
      farmId: FARM_ID,
      uid: OWNER_UID,
      email: "owner@mamafarm.ke",
      displayName: "Mary Wanjiku",
      role: "owner",
      active: true,
      memberUids: [OWNER_UID],
      createdAt: ts,
      updatedAt: ts,
    }
  );
  await assertSucceeds(batch.commit());

  // Outsider cannot self-assign into farm without invite
  const outsiderDb = authCtx(OUTSIDER_UID, "outsider@other.ke").firestore();
  await assertFails(
    outsiderDb
      .collection("farms")
      .doc(FARM_ID)
      .collection("members")
      .doc(OUTSIDER_UID)
      .set({
        farmId: FARM_ID,
        uid: OUTSIDER_UID,
        email: "outsider@other.ke",
        displayName: "Attacker",
        role: "owner",
        active: true,
        memberUids: [OUTSIDER_UID],
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Owner invites cashier
  const inviteId = "inv_cashier_1";
  await assertSucceeds(
    ownerDb.collection("farmInvites").doc(inviteId).set({
      farmId: FARM_ID,
      farmName: "MamaFarm Nakuru",
      farmOwnerUid: OWNER_UID,
      invitedEmail: "cashier@mamafarm.ke",
      role: "cashier",
      status: "pending",
      invitedByUid: OWNER_UID,
      invitedByName: "Mary Wanjiku",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Unverified email spoof with matching email fails!
  const spoofCashierDb = authCtx(CASHIER_UID, "cashier@mamafarm.ke", false).firestore();
  await assertFails(
    spoofCashierDb
      .collection("farmInvites")
      .where("invitedEmail", "==", "cashier@mamafarm.ke")
      .get()
  );

  // Verified cashier can query invite and accept atomically with matching role ONLY
  const cashierDb = authCtx(CASHIER_UID, "cashier@mamafarm.ke", true).firestore();
  await assertSucceeds(
    cashierDb
      .collection("farmInvites")
      .where("invitedEmail", "==", "cashier@mamafarm.ke")
      .get()
  );

  // Trying to escalate to owner during invite acceptance fails
  const badBatch = cashierDb.batch();
  badBatch.update(cashierDb.collection("farmInvites").doc(inviteId), {
    status: "accepted",
    updatedAt: pastDate(1000),
  });
  badBatch.set(
    cashierDb.collection("farms").doc(FARM_ID).collection("members").doc(CASHIER_UID),
    {
      farmId: FARM_ID,
      uid: CASHIER_UID,
      email: "cashier@mamafarm.ke",
      displayName: "Grace Achieng",
      role: "owner",
      active: true,
      inviteId,
      memberUids: [OWNER_UID, CASHIER_UID],
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    }
  );
  await assertFails(badBatch.commit());

  // Valid invite acceptance succeeds atomically
  const okBatch = cashierDb.batch();
  okBatch.update(cashierDb.collection("farmInvites").doc(inviteId), {
    status: "accepted",
    updatedAt: pastDate(1000),
  });
  okBatch.set(
    cashierDb.collection("farms").doc(FARM_ID).collection("members").doc(CASHIER_UID),
    {
      farmId: FARM_ID,
      uid: CASHIER_UID,
      email: "cashier@mamafarm.ke",
      displayName: "Grace Achieng",
      role: "cashier",
      active: true,
      inviteId,
      memberUids: [OWNER_UID, CASHIER_UID],
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    }
  );
  okBatch.update(cashierDb.collection("farms").doc(FARM_ID), {
    memberUids: [OWNER_UID, CASHIER_UID],
    updatedAt: pastDate(1000),
  });
  await assertSucceeds(okBatch.commit());
});

test("RBAC enforcement across POS, Poultry, Purchases, Approvals, and Audit Logs", async () => {
  await seedFarmWithRoles();
  const ts = pastDate();
  const allMembers = [OWNER_UID, MANAGER_UID, CASHIER_UID, SUPERVISOR_UID];

  const ownerDb = authCtx(OWNER_UID, "owner@mamafarm.ke").firestore();
  const managerDb = authCtx(MANAGER_UID, "manager@mamafarm.ke").firestore();
  const cashierDb = authCtx(CASHIER_UID, "cashier@mamafarm.ke").firestore();
  const supervisorDb = authCtx(SUPERVISOR_UID, "sup@mamafarm.ke").firestore();
  const outsiderDb = authCtx(OUTSIDER_UID, "outsider@other.ke").firestore();

  // 1. Supervisor creates flock & inventory item; Cashier cannot create flock
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("flocks").doc("flock_1").set({
      farmId: FARM_ID,
      name: "Batch A",
      birdType: "layers",
      houseName: "Pen 1",
      initialCount: 500,
      currentCount: 500,
      totalMortality: 0,
      totalEggsUsable: 0,
      totalEggsRejected: 0,
      totalFeedCostKes: 0,
      acquisitionCostKes: 250000,
      status: "active",
      memberUids: allMembers,
      createdByUid: CASHIER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    supervisorDb.collection("farms").doc(FARM_ID).collection("flocks").doc("flock_1").set({
      farmId: FARM_ID,
      name: "Batch A",
      birdType: "layers",
      houseName: "Pen 1",
      initialCount: 500,
      currentCount: 500,
      totalMortality: 0,
      totalEggsUsable: 0,
      totalEggsRejected: 0,
      totalFeedCostKes: 0,
      acquisitionCostKes: 250000,
      status: "active",
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Owner creates retail inventory item; Cashier performs valid POS Sale + Line Item + Stock deduction
  await assertSucceeds(
    ownerDb.collection("farms").doc(FARM_ID).collection("inventoryItems").doc("item_eggs").set({
      farmId: FARM_ID,
      sku: "EGG-TRAY",
      name: "Fresh Eggs Tray (30s)",
      category: "eggs",
      unit: "trays",
      centralStoreQty: 10,
      poultryQty: 5,
      cropQty: 0,
      retailQty: 20,
      totalQty: 35,
      avgUnitCostKes: 280,
      retailPriceKes: 420,
      reorderThreshold: 5,
      memberUids: allMembers,
      createdByUid: OWNER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const saleBatch = cashierDb.batch();
  const saleRef = cashierDb.collection("farms").doc(FARM_ID).collection("sales").doc("sale_1");
  saleBatch.set(saleRef, {
    farmId: FARM_ID,
    receiptNumber: "MF-1001",
    customerName: "Walk-in Customer",
    subtotalKes: 840,
    discountKes: 0,
    totalKes: 840,
    cogsKes: 560,
    paymentMethod: "mpesa",
    mpesaCode: "SHX492KL10",
    itemCount: 1,
    itemsSummary: "Fresh Eggs Tray (30s) x2",
    cashierUid: CASHIER_UID,
    cashierName: "Grace Achieng",
    voided: false,
    memberUids: allMembers,
    createdByUid: CASHIER_UID,
    createdAt: ts,
    updatedAt: ts,
  });
  saleBatch.set(saleRef.collection("items").doc("line_1"), {
    farmId: FARM_ID,
    saleId: "sale_1",
    itemId: "item_eggs",
    itemName: "Fresh Eggs Tray (30s)",
    unit: "trays",
    quantity: 2,
    unitPriceKes: 420,
    unitCostKes: 280,
    lineTotalKes: 840,
    lineCogsKes: 560,
    memberUids: allMembers,
    createdByUid: CASHIER_UID,
    createdAt: ts,
    updatedAt: ts,
  });
  saleBatch.update(
    cashierDb.collection("farms").doc(FARM_ID).collection("inventoryItems").doc("item_eggs"),
    {
      retailQty: 18,
      totalQty: 33,
      updatedAt: pastDate(1000),
    }
  );
  await assertSucceeds(saleBatch.commit());

  // 3. Cashier cannot increase inventory or inject ghost fields or @DocumentId "id"
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("inventoryItems").doc("item_eggs").update({
      retailQty: 100,
      totalQty: 115,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    ownerDb.collection("farms").doc(FARM_ID).collection("inventoryItems").doc("item_ghost").set({
      id: "item_ghost",
      farmId: FARM_ID,
      sku: "GHOST",
      name: "Ghost",
      category: "retail_goods",
      unit: "pcs",
      centralStoreQty: 1,
      poultryQty: 0,
      cropQty: 0,
      retailQty: 0,
      totalQty: 1,
      avgUnitCostKes: 10,
      retailPriceKes: 20,
      reorderThreshold: 1,
      memberUids: allMembers,
      createdByUid: OWNER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 4. Approval Workflow: Manager requests approval -> cannot self-approve -> Owner approves -> Terminal locked!
  await assertSucceeds(
    managerDb.collection("farms").doc(FARM_ID).collection("approvals").doc("apr_1").set({
      farmId: FARM_ID,
      requestType: "expense",
      department: "poultry",
      title: "Generator Repair",
      details: "Urgent fuel pump repair",
      amountKes: 12000,
      paymentChannel: "mpesa",
      mpesaCode: "SHX99102",
      status: "pending",
      requestedByUid: MANAGER_UID,
      requestedByName: "Peter Kamau",
      memberUids: allMembers,
      createdByUid: MANAGER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    managerDb.collection("farms").doc(FARM_ID).collection("approvals").doc("apr_1").update({
      status: "approved",
      reviewedByUid: MANAGER_UID,
      reviewedByName: "Peter Kamau",
      reviewNote: "Self approved",
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    ownerDb.collection("farms").doc(FARM_ID).collection("approvals").doc("apr_1").update({
      status: "approved",
      reviewedByUid: OWNER_UID,
      reviewedByName: "Mary Wanjiku",
      reviewNote: "Verified invoice",
      updatedAt: pastDate(1000),
    })
  );
  // Terminal state lock: cannot flip back to rejected
  await assertFails(
    ownerDb.collection("farms").doc(FARM_ID).collection("approvals").doc("apr_1").update({
      status: "rejected",
      reviewedByUid: OWNER_UID,
      reviewedByName: "Mary Wanjiku",
      reviewNote: "Reversal",
      updatedAt: pastDate(500),
    })
  );

  // 5. Audit Logs are strictly append-only (no edits to summary/action, no deletes)
  await assertSucceeds(
    cashierDb.collection("farms").doc(FARM_ID).collection("auditLogs").doc("log_1").set({
      farmId: FARM_ID,
      actorUid: CASHIER_UID,
      actorName: "Grace Achieng",
      actorRole: "cashier",
      department: "retail_shop",
      action: "SALE_COMPLETED",
      entityType: "Sale",
      entityId: "sale_1",
      summary: "Completed receipt MF-1001 for KES 840",
      memberUids: allMembers,
      createdAt: ts,
    })
  );
  await assertFails(
    ownerDb.collection("farms").doc(FARM_ID).collection("auditLogs").doc("log_1").update({
      summary: "Tampered log",
    })
  );
  await assertFails(
    ownerDb.collection("farms").doc(FARM_ID).collection("auditLogs").doc("log_1").delete()
  );

  // 6. Query alignment & cross-farm isolation
  await assertSucceeds(
    supervisorDb
      .collection("farms")
      .doc(FARM_ID)
      .collection("flocks")
      .where("memberUids", "array-contains", SUPERVISOR_UID)
      .get()
  );
  await assertFails(
    supervisorDb.collection("farms").doc(FARM_ID).collection("flocks").get()
  );
  await assertFails(
    ownerDb
      .collection("farms")
      .doc(OTHER_FARM_ID)
      .collection("flocks")
      .doc("other_flock")
      .get()
  );
  await assertFails(
    ownerDb
      .collection("farms")
      .doc(OTHER_FARM_ID)
      .collection("flocks")
      .where("memberUids", "array-contains", OUTSIDER_UID)
      .get()
  );
  await assertFails(
    ownerDb
      .collection("farms")
      .doc(OTHER_FARM_ID)
      .collection("flocks")
      .where("memberUids", "array-contains", OWNER_UID)
      .get()
  );
  await assertFails(
    outsiderDb
      .collection("farms")
      .doc(FARM_ID)
      .collection("flocks")
      .doc("flock_1")
      .get()
  );
  await assertFails(
    outsiderDb
      .collection("farms")
      .doc(FARM_ID)
      .collection("flocks")
      .where("memberUids", "array-contains", OWNER_UID)
      .get()
  );
});

test("Dynamic per-farm Manager limits, invitedName pre-registration, and deactivated staff lockout", async () => {
  await seedFarmWithRoles();
  const ts = pastDate();
  const ownerDb = authCtx(OWNER_UID, "owner@mamafarm.ke").firestore();
  const managerDb = authCtx(MANAGER_UID, "manager@mamafarm.ke").firestore();
  const cashierDb = authCtx(CASHIER_UID, "cashier@mamafarm.ke").firestore();

  // Owner updates dynamic Manager limits cleanly
  await assertSucceeds(
    ownerDb.collection("farms").doc(FARM_ID).update({
      managerDirectExpenseLimitKes: 60000,
      managerMaxDiscountPercent: 30,
      updatedAt: pastDate(1000),
    })
  );

  // Manager cannot alter their own limits or set invalid discount > 100%
  await assertFails(
    managerDb.collection("farms").doc(FARM_ID).update({
      managerDirectExpenseLimitKes: 500000,
      managerMaxDiscountPercent: 80,
      updatedAt: pastDate(800),
    })
  );
  await assertFails(
    ownerDb.collection("farms").doc(FARM_ID).update({
      managerMaxDiscountPercent: 120,
      updatedAt: pastDate(700),
    })
  );

  // Manager can pre-register a supervisor with invitedName
  await assertSucceeds(
    managerDb.collection("farmInvites").doc("inv_sup_pre").set({
      farmId: FARM_ID,
      farmName: "MamaFarm Nakuru",
      farmOwnerUid: OWNER_UID,
      invitedEmail: "newsup@mamafarm.ke",
      invitedName: "Samuel Bett",
      role: "supervisor",
      status: "pending",
      invitedByUid: MANAGER_UID,
      invitedByName: "Peter Kamau",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner deactivates Cashier -> Cashier is immediately locked out of single reads, list queries, & writes
  await assertSucceeds(
    ownerDb.collection("farms").doc(FARM_ID).collection("members").doc(CASHIER_UID).update({
      role: "cashier",
      active: false,
      updatedAt: pastDate(600),
    })
  );
  await assertFails(
    cashierDb
      .collection("farms")
      .doc(FARM_ID)
      .collection("sales")
      .where("memberUids", "array-contains", CASHIER_UID)
      .get()
  );
  await assertFails(
    cashierDb
      .collection("farms")
      .doc(FARM_ID)
      .collection("inventoryItems")
      .where("memberUids", "array-contains", CASHIER_UID)
      .get()
  );
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("customers").doc("cust_x").set({
      farmId: FARM_ID,
      name: "Blocked Cust",
      phone: "0700000000",
      customerType: "retail",
      creditLimitKes: 0,
      balanceDueKes: 0,
      memberUids: ALL_MEMBERS,
      createdByUid: CASHIER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Cross-department Poultry, Crop, Shared Inventory, Transfers, and Retail provenance schemas", async () => {
  await seedFarmWithRoles();
  const ts = pastDate();
  const allMembers = [OWNER_UID, MANAGER_UID, CASHIER_UID, SUPERVISOR_UID];
  const supervisorDb = authCtx(SUPERVISOR_UID, "sup@mamafarm.ke").firestore();
  const cashierDb = authCtx(CASHIER_UID, "cashier@mamafarm.ke").firestore();

  // 1. Supervisor creates origin-tagged Meat & Crop Produce inventory SKUs
  await assertSucceeds(
    supervisorDb.collection("farms").doc(FARM_ID).collection("inventoryItems").doc("item_broiler_meat").set({
      farmId: FARM_ID,
      sku: "MEAT-BRL-01",
      name: "Dressed Broiler Chicken",
      category: "meat",
      unit: "kg",
      sourceDepartment: "poultry",
      originLabel: "House B Broilers",
      centralStoreQty: 0,
      poultryQty: 0,
      cropQty: 0,
      retailQty: 0,
      totalQty: 0,
      avgUnitCostKes: 0,
      retailPriceKes: 580,
      reorderThreshold: 10,
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    supervisorDb.collection("farms").doc(FARM_ID).collection("inventoryItems").doc("item_maize").set({
      farmId: FARM_ID,
      sku: "CRP-MZE-01",
      name: "Dry Maize Grain",
      category: "crop_produce",
      unit: "kg",
      sourceDepartment: "crops",
      originLabel: "Block 2 Maize",
      centralStoreQty: 0,
      poultryQty: 0,
      cropQty: 200,
      retailQty: 0,
      totalQty: 200,
      avgUnitCostKes: 42,
      retailPriceKes: 70,
      reorderThreshold: 20,
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Supervisor creates broiler flock linked to Meat SKU and records bird harvest + auto-transfer
  await assertSucceeds(
    supervisorDb.collection("farms").doc(FARM_ID).collection("flocks").doc("flock_broiler").set({
      farmId: FARM_ID,
      name: "Broiler Batch 1",
      birdType: "broilers",
      houseName: "House B",
      defaultProduceItemId: "item_broiler_meat",
      initialCount: 100,
      currentCount: 100,
      totalMortality: 0,
      totalBirdsHarvested: 0,
      totalMeatYieldKg: 0,
      totalEggsUsable: 0,
      totalEggsRejected: 0,
      totalFeedCostKes: 20000,
      acquisitionCostKes: 15000,
      status: "active",
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const harvestBatch = supervisorDb.batch();
  harvestBatch.update(supervisorDb.collection("farms").doc(FARM_ID).collection("flocks").doc("flock_broiler"), {
    currentCount: 75,
    totalBirdsHarvested: 25,
    totalMeatYieldKg: 42.5,
    updatedAt: pastDate(1000),
  });
  harvestBatch.set(supervisorDb.collection("farms").doc(FARM_ID).collection("poultryLogs").doc("log_harvest_1"), {
    farmId: FARM_ID,
    flockId: "flock_broiler",
    flockName: "Broiler Batch 1",
    logType: "bird_harvest",
    eggsCollected: 0,
    eggsRejected: 0,
    usableEggs: 0,
    birdsHarvested: 25,
    dressedWeightKg: 42.5,
    produceInventoryItemId: "item_broiler_meat",
    inventoryCreditQty: 42.5,
    autoTransferredToRetail: true,
    feedQty: 0,
    mortalityCount: 0,
    costKes: 8750,
    notes: "First broiler dress-out",
    memberUids: allMembers,
    createdByUid: SUPERVISOR_UID,
    createdAt: ts,
    updatedAt: ts,
  });
  harvestBatch.update(supervisorDb.collection("farms").doc(FARM_ID).collection("inventoryItems").doc("item_broiler_meat"), {
    originBatchId: "flock_broiler",
    retailQty: 42.5,
    totalQty: 42.5,
    avgUnitCostKes: 205.88,
    updatedAt: pastDate(1000),
  });
  harvestBatch.set(supervisorDb.collection("farms").doc(FARM_ID).collection("stockMovements").doc("mv_bh_1"), {
    farmId: FARM_ID,
    itemId: "item_broiler_meat",
    itemName: "Dressed Broiler Chicken",
    movementType: "bird_harvest",
    department: "poultry",
    quantityDelta: 42.5,
    unitCostKes: 205.88,
    referenceId: "log_harvest_1",
    notes: "Harvested 25 birds",
    memberUids: allMembers,
    createdByUid: SUPERVISOR_UID,
    createdAt: ts,
    updatedAt: ts,
  });
  harvestBatch.set(supervisorDb.collection("farms").doc(FARM_ID).collection("stockTransfers").doc("tr_auto_1"), {
    farmId: FARM_ID,
    itemId: "item_broiler_meat",
    itemName: "Dressed Broiler Chicken",
    sourceDepartment: "poultry",
    destinationDepartment: "retail_shop",
    transferReason: "auto_harvest_to_retail",
    referenceId: "log_harvest_1",
    quantity: 42.5,
    unitCostKes: 205.88,
    notes: "Auto-transferred to Retail Shop",
    memberUids: allMembers,
    createdByUid: SUPERVISOR_UID,
    createdAt: ts,
    updatedAt: ts,
  });
  await assertSucceeds(harvestBatch.commit());

  // 3. Cannot harvest more birds than initialCount minus mortality
  await assertFails(
    supervisorDb.collection("farms").doc(FARM_ID).collection("flocks").doc("flock_broiler").update({
      currentCount: 0,
      totalBirdsHarvested: 105,
      updatedAt: pastDate(500),
    })
  );

  // 4. Internal crop-to-poultry feed transfer + internal_consumption movement succeeds
  const feedBatch = supervisorDb.batch();
  feedBatch.set(supervisorDb.collection("farms").doc(FARM_ID).collection("stockTransfers").doc("tr_feed_1"), {
    farmId: FARM_ID,
    itemId: "item_maize",
    itemName: "Dry Maize Grain",
    sourceDepartment: "crops",
    destinationDepartment: "poultry",
    transferReason: "crop_to_poultry_feed",
    referenceId: "log_feed_1",
    quantity: 30,
    unitCostKes: 42,
    notes: "Internal feed from Crop Store",
    memberUids: allMembers,
    createdByUid: SUPERVISOR_UID,
    createdAt: ts,
    updatedAt: ts,
  });
  feedBatch.set(supervisorDb.collection("farms").doc(FARM_ID).collection("stockMovements").doc("mv_feed_1"), {
    farmId: FARM_ID,
    itemId: "item_maize",
    itemName: "Dry Maize Grain",
    movementType: "internal_consumption",
    department: "poultry",
    quantityDelta: -30,
    unitCostKes: 42,
    referenceId: "log_feed_1",
    notes: "Issued 30 kg crop produce to Broiler Batch 1",
    memberUids: allMembers,
    createdByUid: SUPERVISOR_UID,
    createdAt: ts,
    updatedAt: ts,
  });
  feedBatch.set(supervisorDb.collection("farms").doc(FARM_ID).collection("poultryLogs").doc("log_feed_1"), {
    farmId: FARM_ID,
    flockId: "flock_broiler",
    flockName: "Broiler Batch 1",
    logType: "feed_issue",
    eggsCollected: 0,
    eggsRejected: 0,
    usableEggs: 0,
    feedItemId: "item_maize",
    feedSourceLocation: "crops",
    feedQty: 30,
    mortalityCount: 0,
    costKes: 1260,
    notes: "Homegrown maize ration",
    memberUids: allMembers,
    createdByUid: SUPERVISOR_UID,
    createdAt: ts,
    updatedAt: ts,
  });
  await assertSucceeds(feedBatch.commit());

  // 5. Cashier sells poultry meat with origin tags on SaleLineItem; cannot modify sourceDepartment
  const posBatch = cashierDb.batch();
  const saleRef = cashierDb.collection("farms").doc(FARM_ID).collection("sales").doc("sale_meat_1");
  posBatch.set(saleRef, {
    farmId: FARM_ID,
    receiptNumber: "MF-M001",
    customerName: "Walk-in Customer",
    subtotalKes: 1160,
    discountKes: 0,
    totalKes: 1160,
    cogsKes: 411.76,
    paymentMethod: "cash",
    itemCount: 1,
    itemsSummary: "Dressed Broiler Chicken x2",
    cashierUid: CASHIER_UID,
    cashierName: "Grace Achieng",
    voided: false,
    memberUids: allMembers,
    createdByUid: CASHIER_UID,
    createdAt: ts,
    updatedAt: ts,
  });
  posBatch.set(saleRef.collection("items").doc("line_meat_1"), {
    farmId: FARM_ID,
    saleId: "sale_meat_1",
    itemId: "item_broiler_meat",
    itemName: "Dressed Broiler Chicken",
    unit: "kg",
    sourceDepartment: "poultry",
    itemCategory: "meat",
    quantity: 2,
    unitPriceKes: 580,
    unitCostKes: 205.88,
    lineTotalKes: 1160,
    lineCogsKes: 411.76,
    memberUids: allMembers,
    createdByUid: CASHIER_UID,
    createdAt: ts,
    updatedAt: ts,
  });
  posBatch.update(cashierDb.collection("farms").doc(FARM_ID).collection("inventoryItems").doc("item_broiler_meat"), {
    retailQty: 40.5,
    totalQty: 40.5,
    updatedAt: pastDate(400),
  });
  await assertSucceeds(posBatch.commit());

  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("inventoryItems").doc("item_broiler_meat").update({
      sourceDepartment: "retail_shop",
      updatedAt: pastDate(200),
    })
  );
});

test("Strict RBAC read/list/write isolation across Poultry, Crop, Retail, Discounts, Ledger, and Audit", async () => {
  await seedFarmWithRoles();
  const ts = pastDate();
  const allMembers = ALL_MEMBERS;
  const ownerDb = authCtx(OWNER_UID, "owner@mamafarm.ke").firestore();
  const managerDb = authCtx(MANAGER_UID, "manager@mamafarm.ke").firestore();
  const supervisorDb = authCtx(SUPERVISOR_UID, "sup@mamafarm.ke").firestore();
  const cashierDb = authCtx(CASHIER_UID, "cashier@mamafarm.ke").firestore();
  const accountantDb = authCtx(ACCOUNTANT_UID, "acct@mamafarm.ke").firestore();

  // Seed representative Poultry, Crop, Retail, Supplier, Purchase, Ledger, and Audit docs
  await assertSucceeds(
    supervisorDb.collection("farms").doc(FARM_ID).collection("flocks").doc("f_rbac_1").set({
      farmId: FARM_ID,
      name: "Layers RBAC",
      birdType: "layers",
      houseName: "House A",
      initialCount: 100,
      currentCount: 100,
      totalMortality: 0,
      totalEggsUsable: 0,
      totalEggsRejected: 0,
      totalFeedCostKes: 0,
      acquisitionCostKes: 20000,
      status: "active",
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    supervisorDb.collection("farms").doc(FARM_ID).collection("plots").doc("plot_rbac_1").set({
      farmId: FARM_ID,
      name: "Plot North",
      acreage: 2.5,
      soilType: "Loam",
      irrigationSource: "Drip",
      status: "planted",
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    supervisorDb.collection("farms").doc(FARM_ID).collection("seasons").doc("season_rbac_1").set({
      farmId: FARM_ID,
      name: "Long Rains",
      startDateLabel: "Mar 2026",
      endDateLabel: "Jul 2026",
      status: "active",
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    supervisorDb.collection("farms").doc(FARM_ID).collection("crops").doc("crop_rbac_1").set({
      farmId: FARM_ID,
      cropName: "Maize",
      variety: "H614",
      plotId: "plot_rbac_1",
      plotName: "Plot North",
      seasonId: "season_rbac_1",
      seasonName: "Long Rains",
      plantedDateLabel: "2026-03-10",
      expectedHarvestLabel: "2026-07-15",
      accumulatedCostKes: 5000,
      harvestedGrossQty: 0,
      harvestedLossQty: 0,
      usableYieldQty: 0,
      status: "planted",
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 1. POULTRY & CROP READ/WRITE ISOLATION
  // Accountant has READ-ONLY access to Poultry & Crop collections
  await assertSucceeds(accountantDb.collection("farms").doc(FARM_ID).collection("flocks").doc("f_rbac_1").get());
  await assertSucceeds(
    accountantDb.collection("farms").doc(FARM_ID).collection("flocks").where("memberUids", "array-contains", ACCOUNTANT_UID).get()
  );
  await assertSucceeds(accountantDb.collection("farms").doc(FARM_ID).collection("crops").doc("crop_rbac_1").get());
  await assertSucceeds(
    accountantDb.collection("farms").doc(FARM_ID).collection("plots").where("memberUids", "array-contains", ACCOUNTANT_UID).get()
  );
  await assertFails(
    accountantDb.collection("farms").doc(FARM_ID).collection("flocks").doc("f_rbac_2").set({
      farmId: FARM_ID,
      name: "Blocked",
      birdType: "layers",
      houseName: "H2",
      initialCount: 10,
      currentCount: 10,
      totalMortality: 0,
      totalEggsUsable: 0,
      totalEggsRejected: 0,
      totalFeedCostKes: 0,
      acquisitionCostKes: 1000,
      status: "active",
      memberUids: allMembers,
      createdByUid: ACCOUNTANT_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    accountantDb.collection("farms").doc(FARM_ID).collection("plots").doc("plot_rbac_1").update({
      acreage: 4.0,
      updatedAt: pastDate(1000),
    })
  );

  // Cashier has ZERO read, list, or write access to Poultry and Crop collections
  await assertFails(cashierDb.collection("farms").doc(FARM_ID).collection("flocks").doc("f_rbac_1").get());
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("flocks").where("memberUids", "array-contains", CASHIER_UID).get()
  );
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("poultryLogs").where("memberUids", "array-contains", CASHIER_UID).get()
  );
  await assertFails(cashierDb.collection("farms").doc(FARM_ID).collection("crops").doc("crop_rbac_1").get());
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("crops").where("memberUids", "array-contains", CASHIER_UID).get()
  );
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("plots").where("memberUids", "array-contains", CASHIER_UID).get()
  );
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("seasons").where("memberUids", "array-contains", CASHIER_UID).get()
  );
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("cropActivities").where("memberUids", "array-contains", CASHIER_UID).get()
  );

  // 2. RETAIL & DISCOUNT CEILINGS
  // Owner configures dynamic Manager POS discount limit to 30%
  await assertSucceeds(
    ownerDb.collection("farms").doc(FARM_ID).update({
      managerMaxDiscountPercent: 30,
      updatedAt: pastDate(2000),
    })
  );

  // Cashier discount within 5% succeeds (42 KES on 840 KES = 5.0%); 10% (84 KES) fails!
  await assertSucceeds(
    cashierDb.collection("farms").doc(FARM_ID).collection("sales").doc("sale_cashier_ok").set({
      farmId: FARM_ID,
      receiptNumber: "MF-C1",
      customerName: "Walk-in",
      subtotalKes: 840,
      discountKes: 42,
      totalKes: 798,
      cogsKes: 560,
      paymentMethod: "cash",
      itemCount: 1,
      itemsSummary: "Eggs x2",
      cashierUid: CASHIER_UID,
      cashierName: "Grace Achieng",
      voided: false,
      memberUids: allMembers,
      createdByUid: CASHIER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("sales").doc("sale_cashier_over").set({
      farmId: FARM_ID,
      receiptNumber: "MF-C2",
      customerName: "Walk-in",
      subtotalKes: 840,
      discountKes: 84,
      totalKes: 756,
      cogsKes: 560,
      paymentMethod: "cash",
      itemCount: 1,
      itemsSummary: "Eggs x2",
      cashierUid: CASHIER_UID,
      cashierName: "Grace Achieng",
      voided: false,
      memberUids: allMembers,
      createdByUid: CASHIER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Manager discount within dynamic 30% succeeds (300 KES on 1000); 40% (400 KES) fails!
  await assertSucceeds(
    managerDb.collection("farms").doc(FARM_ID).collection("sales").doc("sale_mgr_ok").set({
      farmId: FARM_ID,
      receiptNumber: "MF-M1",
      customerName: "Wholesale",
      subtotalKes: 1000,
      discountKes: 300,
      totalKes: 700,
      cogsKes: 500,
      paymentMethod: "mpesa",
      itemCount: 1,
      itemsSummary: "Produce x5",
      cashierUid: MANAGER_UID,
      cashierName: "Peter Kamau",
      voided: false,
      memberUids: allMembers,
      createdByUid: MANAGER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    managerDb.collection("farms").doc(FARM_ID).collection("sales").doc("sale_mgr_over").set({
      farmId: FARM_ID,
      receiptNumber: "MF-M2",
      customerName: "Wholesale",
      subtotalKes: 1000,
      discountKes: 400,
      totalKes: 600,
      cogsKes: 500,
      paymentMethod: "cash",
      itemCount: 1,
      itemsSummary: "Produce x5",
      cashierUid: MANAGER_UID,
      cashierName: "Peter Kamau",
      voided: false,
      memberUids: allMembers,
      createdByUid: MANAGER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Supervisor is completely blocked from Retail sales & customers (get, list, create)
  await assertFails(supervisorDb.collection("farms").doc(FARM_ID).collection("sales").doc("sale_cashier_ok").get());
  await assertFails(
    supervisorDb.collection("farms").doc(FARM_ID).collection("sales").where("memberUids", "array-contains", SUPERVISOR_UID).get()
  );
  await assertFails(
    supervisorDb.collection("farms").doc(FARM_ID).collection("customers").where("memberUids", "array-contains", SUPERVISOR_UID).get()
  );
  await assertFails(
    supervisorDb.collection("farms").doc(FARM_ID).collection("customers").doc("cust_sup_fail").set({
      farmId: FARM_ID,
      name: "Blocked",
      phone: "0700000001",
      customerType: "retail",
      creditLimitKes: 0,
      balanceDueKes: 0,
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Accountant is READ-ONLY on Retail sales (can read/list, cannot create or void)
  await assertSucceeds(accountantDb.collection("farms").doc(FARM_ID).collection("sales").doc("sale_cashier_ok").get());
  await assertSucceeds(
    accountantDb.collection("farms").doc(FARM_ID).collection("sales").where("memberUids", "array-contains", ACCOUNTANT_UID).get()
  );
  await assertFails(
    accountantDb.collection("farms").doc(FARM_ID).collection("sales").doc("sale_acct_fail").set({
      farmId: FARM_ID,
      receiptNumber: "MF-A1",
      customerName: "Walk-in",
      subtotalKes: 100,
      discountKes: 0,
      totalKes: 100,
      cogsKes: 50,
      paymentMethod: "cash",
      itemCount: 1,
      itemsSummary: "Eggs x1",
      cashierUid: ACCOUNTANT_UID,
      cashierName: "Faith Njeri",
      voided: false,
      memberUids: allMembers,
      createdByUid: ACCOUNTANT_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    accountantDb.collection("farms").doc(FARM_ID).collection("sales").doc("sale_cashier_ok").update({
      voided: true,
      updatedAt: pastDate(500),
    })
  );

  // 3. LEDGER, STOCK MOVEMENTS, PURCHASES, AND AUDIT ISOLATION
  // Cashier & Supervisor cannot list ledgerEntries, auditLogs, or purchases
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("ledgerEntries").where("memberUids", "array-contains", CASHIER_UID).get()
  );
  await assertFails(
    supervisorDb.collection("farms").doc(FARM_ID).collection("ledgerEntries").where("memberUids", "array-contains", SUPERVISOR_UID).get()
  );
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("auditLogs").where("memberUids", "array-contains", CASHIER_UID).get()
  );
  await assertFails(
    supervisorDb.collection("farms").doc(FARM_ID).collection("auditLogs").where("memberUids", "array-contains", SUPERVISOR_UID).get()
  );
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("purchases").where("memberUids", "array-contains", CASHIER_UID).get()
  );
  await assertFails(
    supervisorDb.collection("farms").doc(FARM_ID).collection("purchases").where("memberUids", "array-contains", SUPERVISOR_UID).get()
  );

  // Accountant CAN read ledgerEntries & auditLogs
  await assertSucceeds(
    accountantDb.collection("farms").doc(FARM_ID).collection("ledgerEntries").where("memberUids", "array-contains", ACCOUNTANT_UID).get()
  );
  await assertSucceeds(
    accountantDb.collection("farms").doc(FARM_ID).collection("auditLogs").where("memberUids", "array-contains", ACCOUNTANT_UID).get()
  );

  // Cashier cannot create 'expense' ledger entries or non-sale stockMovements
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("ledgerEntries").doc("led_cashier_exp").set({
      farmId: FARM_ID,
      entryType: "expense",
      department: "retail_shop",
      category: "Misc",
      amountKes: 500,
      channel: "cash",
      description: "Unauthorized expense",
      referenceId: "ref_1",
      memberUids: allMembers,
      createdByUid: CASHIER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    cashierDb.collection("farms").doc(FARM_ID).collection("stockMovements").doc("mv_cashier_adj").set({
      farmId: FARM_ID,
      itemId: "item_1",
      itemName: "Eggs",
      movementType: "adjustment",
      department: "retail_shop",
      quantityDelta: 50,
      unitCostKes: 200,
      referenceId: "ref_1",
      notes: "Unauthorized stock boost",
      memberUids: allMembers,
      createdByUid: CASHIER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    cashierDb.collection("farms").doc(FARM_ID).collection("ledgerEntries").doc("led_cashier_inc").set({
      farmId: FARM_ID,
      entryType: "income",
      department: "retail_shop",
      category: "Retail Sales",
      amountKes: 798,
      channel: "cash",
      description: "POS Receipt MF-C1",
      referenceId: "sale_cashier_ok",
      memberUids: allMembers,
      createdByUid: CASHIER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Supervisor cannot create 'retail_shop' or 'income' ledger entries, but can post crop expense
  await assertFails(
    supervisorDb.collection("farms").doc(FARM_ID).collection("ledgerEntries").doc("led_sup_retail").set({
      farmId: FARM_ID,
      entryType: "income",
      department: "retail_shop",
      category: "Retail Sales",
      amountKes: 500,
      channel: "cash",
      description: "Unauthorized income",
      referenceId: "ref_2",
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    supervisorDb.collection("farms").doc(FARM_ID).collection("ledgerEntries").doc("led_sup_crop").set({
      farmId: FARM_ID,
      entryType: "expense",
      department: "crops",
      category: "Crop Field Labor",
      amountKes: 1500,
      channel: "mpesa",
      description: "Weeding Plot North",
      referenceId: "crop_rbac_1",
      memberUids: allMembers,
      createdByUid: SUPERVISOR_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});




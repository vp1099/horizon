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

function validTaskPayload(uid, overrides = {}) {
  const nowPast = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "Morning run",
    notes: "5km along the river trail",
    horizon: "DAILY",
    status: "PENDING",
    priority: "HIGH",
    scheduledAtMillis: Date.now() + 3600000,
    reminderEnabled: true,
    repeatEnabled: true,
    repeatStartDateKey: "2027-01-01",
    repeatEndDateKey: "2027-01-15",
    repeatDaysCsv: "1,2,3,4,5",
    currentCycleKey: "2027-01-01",
    source: "MANUAL",
    createdAt: nowPast,
    updatedAt: nowPast,
    ...overrides,
  };
}

function validLogPayload(uid, overrides = {}) {
  const nowPast = new Date(Date.now() - 2000);
  return {
    userId: uid,
    taskId: "task_1",
    title: "Morning run",
    horizon: "DAILY",
    cycleKey: "2026-12-31",
    dateKey: "2026-12-31",
    status: "COMPLETED",
    recordedAtMillis: Date.now() - 3600000,
    createdAt: nowPast,
    updatedAt: nowPast,
    ...overrides,
  };
}

test("Unauthenticated user: cannot read or write tasks or taskLogs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("tasks").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("taskLogs").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").set(
      validTaskPayload(ALICE_UID)
    )
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("taskLogs").doc("task_1_2026-12-31").set(
      validLogPayload(ALICE_UID)
    )
  );
});

test("Owner: valid Kotlin create, rollover update, taskLog history create/update, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const tasksRef = aliceDb.collection("users").doc(ALICE_UID).collection("tasks");
  const logsRef = aliceDb.collection("users").doc(ALICE_UID).collection("taskLogs");

  await assertSucceeds(tasksRef.doc("task_1").set(validTaskPayload(ALICE_UID)));
  await assertSucceeds(tasksRef.get());

  // Legacy payload without repeatEnabled or currentCycleKey still works
  await assertSucceeds(
    tasksRef.doc("legacy_task").set({
      userId: ALICE_UID,
      title: "Renew passport",
      horizon: "MONTHLY",
      status: "PENDING",
      priority: "MEDIUM",
      reminderEnabled: false,
      source: "AI_PASTED",
      createdAt: new Date(Date.now() - 2000),
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Cycle rollover update resets status, advances cycle key & scheduledAtMillis
  await assertSucceeds(
    tasksRef.doc("task_1").update({
      status: "PENDING",
      currentCycleKey: "2027-01-02",
      scheduledAtMillis: Date.now() + 86400000,
      completedAtMillis: null,
      repeatEnabled: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // History log create & status update
  await assertSucceeds(logsRef.doc("task_1_2026-12-31").set(validLogPayload(ALICE_UID)));
  await assertSucceeds(logsRef.get());
  await assertSucceeds(
    logsRef.doc("task_1_2026-12-31").update({
      status: "DEFERRED",
      recordedAtMillis: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  await assertSucceeds(logsRef.doc("task_1_2026-12-31").delete());
  await assertSucceeds(tasksRef.doc("task_1").delete());
});

test("Cross-user isolation: Bob cannot read or mutate Alice's tasks or taskLogs", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore()
      .collection("users").doc(ALICE_UID).collection("tasks").doc("alice_task")
      .set(validTaskPayload(ALICE_UID));
    await context.firestore()
      .collection("users").doc(ALICE_UID).collection("taskLogs").doc("alice_task_2026-12-31")
      .set(validLogPayload(ALICE_UID, { taskId: "alice_task" }));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceTasksAsBob = bobDb.collection("users").doc(ALICE_UID).collection("tasks");
  const aliceLogsAsBob = bobDb.collection("users").doc(ALICE_UID).collection("taskLogs");

  await assertFails(aliceTasksAsBob.get());
  await assertFails(aliceTasksAsBob.doc("alice_task").get());
  await assertFails(aliceLogsAsBob.get());
  await assertFails(aliceLogsAsBob.doc("alice_task_2026-12-31").get());
  await assertFails(aliceLogsAsBob.doc("alice_task_2026-12-31").update({
    status: "NOT_COMPLETED",
    updatedAt: new Date(Date.now() - 100),
  }));
});

test("Schema validation: rejects invalid task and log fields or immutable mutations", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const tasksRef = aliceDb.collection("users").doc(ALICE_UID).collection("tasks");
  const logsRef = aliceDb.collection("users").doc(ALICE_UID).collection("taskLogs");

  await assertFails(tasksRef.doc("bad_id").set(validTaskPayload(ALICE_UID, { id: "bad_id" })));
  await assertFails(tasksRef.doc("bad_repeat").set(validTaskPayload(ALICE_UID, { repeatEnabled: "yes" })));
  await assertFails(tasksRef.doc("bad_range").set(validTaskPayload(ALICE_UID, { repeatEndDateKey: "2027-01-01-EXTRA-LONG" })));
  await assertFails(tasksRef.doc("bad_cycle").set(validTaskPayload(ALICE_UID, { currentCycleKey: "x".repeat(40) })));
  await assertFails(logsRef.doc("bad_log_id").set(validLogPayload(ALICE_UID, { id: "bad_log_id" })));
  await assertFails(logsRef.doc("bad_log_status").set(validLogPayload(ALICE_UID, { status: "DONE" })));

  await assertSucceeds(logsRef.doc("good_log").set(validLogPayload(ALICE_UID)));
  await assertFails(logsRef.doc("good_log").update({
    cycleKey: "2027-01-01",
    updatedAt: new Date(Date.now() - 200),
  }));
  await assertFails(logsRef.doc("good_log").update({
    taskId: "other_task",
    updatedAt: new Date(Date.now() - 200),
  }));
});

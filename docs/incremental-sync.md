# Incremental Sync: lastUpdated, Soft Delete & Sync State

This note explains how the app avoids re-downloading all Firestore data on every launch. It covers what was built, why each piece exists, and what still isn't covered.

---

## 1. The problem

All Firestore listeners live in `SessionSyncViewModel`, so there is one listener per collection instead of one per screen. But every cold start still began each listener from scratch:

- duties for the current and next month were read again,
- **all** applications were read again for the admin, which keeps growing,
- one user's applications were read again for a volunteer.

Firestore charges a read for every document in a listener's first result, unless the same listener reconnects within about 30 minutes. So most of the reads on every launch were for data the phone already had.

## 2. The idea in one line

> Download everything **once**, remember **when** you last synced, and after that only ask Firestore for documents **changed since then**.

Three things make this work:

1. Every duty and application document has a **`lastUpdated`** field (server time of the last change).
2. Deletes are **soft deletes** (`deleted = true`) instead of real deletes.
3. Room has a **`sync_state`** table that remembers the last sync time per listener.

---

## 3. `lastUpdated`: when a document last changed

**Firestore models** (`data/model/FirestoreDuty.kt`, `FirestoreDutyApplication.kt`):

```kotlin
@ServerTimestamp val lastUpdated: Timestamp? = null,
val deleted: Boolean = false
```

- `@ServerTimestamp`: when a model is saved with `.set(...)` and `lastUpdated` is `null`, Firestore fills in **its own server time**. That's how `createDuty` and `createDutyApplication` get stamped without extra code.
- The server clock is used instead of the phone clock, because phone clocks can be wrong.

**Every write must "stamp" `lastUpdated`.** Updates that don't use the model must set it by hand:

```kotlin
batch.update(dutyDoc, mapOf(
    "btsReservedCount" to FieldValue.increment(1),
    "lastUpdated" to FieldValue.serverTimestamp()
))
```

If a write changes a document without changing `lastUpdated`, other phones never see that change, because to them the document looks unchanged.

Places that stamp it in `DutyRepositoryImpl`: `createDuty` (via model), `createDutyApplication` (application via model, duty count by hand), `deleteApplication` (both documents by hand), `deleteDuty` (by hand).

---

## 4. Soft delete: why documents are no longer really deleted

The "only changed since" query can't return a document that **doesn't exist**. With real deletes, a phone that was closed at delete time would never learn about the delete and would keep the stale row in Room forever.

So a delete now **updates** the document instead of removing it:

```kotlin
// deleteApplication / deleteDuty
update(mapOf(
    "deleted" to true,
    "lastUpdated" to FieldValue.serverTimestamp()
))
```

- The document changed, so it shows up in "changed since" for every phone.
- The listener sees `deleted == true` and **removes it from Room**.
- The document stays in Firestore. It's tiny (a few hundred bytes), so storage isn't a concern. A cleanup job could hard-delete old soft-deleted documents later if needed.
- **Re-applying** after a cancel works: `batch.set(...)` overwrites the whole document, so `deleted` goes back to `false`.
- `deleteApplication` treats "doesn't exist" **or** "`deleted == true`" as already cancelled.

**Why `change.type` alone isn't enough:** a soft delete is an edit, so Firestore reports it as `MODIFIED`, or as `ADDED` on a later launch, never as `REMOVED`. The listener must look inside the document with `doc.getBoolean("deleted") == true`. `REMOVED` is still handled, for documents hard-deleted from the console while a listener is open.

> **Don't hard-delete from the Firestore console.** Phones that are closed at that moment never find out. Instead, set `deleted = true` and `lastUpdated` to now (field type "timestamp").

---

## 5. `sync_state` table: remembering the last sync time

**Files:** `data/room/sync/SyncStateEntity.kt`, `data/room/sync/SyncStateDao.kt`, added to `DutyDatabase` (version 4).

```kotlin
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val syncKey: String,
    val lastSyncMillis: Long
)
```

### What a sync key is

A **name for one row**, so each listener has **its own** last sync time. Listeners finish at different moments; with a single shared time, one listener could "borrow" another's time and skip its own full fetch.

| syncKey | Used by | Changes over time? |
|---|---|---|
| `duties_window_<first day of month>`, e.g. `duties_window_2026-12-01` | duty listener | Yes, a new key each month |
| `applications_all` | admin application listener | No |
| `applications_user_<uid>` | volunteer application listener | No (per user) |
| `duties_history` | admin one-time history fetch | No ("done" marker) |

`syncKey` is the primary key, so `save()` with the same key **overwrites** the row instead of adding a new one.

### DAO functions

| Function | What it does |
|---|---|
| `getLastSync(key)` | Saved time for this listener, or `null` if it never synced |
| `save(state)` | Writes or overwrites the time after a successful sync |
| `deleteOldDutyWindows(currentKey)` | Removes old months' `duties_window_...` rows (housekeeping only) |
| `clearAll()` | Wipes the table on logout |

### Example table over time (admin)

| syncKey | lastSyncMillis |
|---|---|
| `duties_window_2027-01-01` | Jan 1, 09:00 |
| `applications_all` | Jan 1, 09:01 |
| `duties_history` | Dec 9 (done marker, value never read) |

On Jan 1 the duty key changes to the new month, there's no row for it yet, so a full fetch of Jan–Feb runs once. The `.onStart { deleteOldDutyWindows(...) }` in `listenToDutyUpdates` removes December's dead row.

---

## 6. `syncedListener`: the shared listener logic

**Location:** `DutyRepositoryImpl.syncedListener(...)` (private).

The three listener functions **keep their names** and are still called from `SessionSyncViewModel` exactly as before. Inside, each one just calls `syncedListener` with its own query and its own Room actions:

```kotlin
override fun listenToApplications(): Flow<Unit> =
    syncedListener(
        syncKey  = "applications_all",
        baseQuery = firestoreDB.collection("applications"),
        onUpsert = { doc -> cacheApplicationDoc(doc) },
        onDelete = { id -> applicationDao.deleteApplicationById(id) }
    )
```

Before, all three listeners had the same skeleton (callbackFlow → addSnapshotListener → loop over changes → awaitClose); only the query and the DAO calls differed. `syncedListener` is that skeleton written once, plus the sync logic. It is **not** an extra Firestore listener; there is still one listener per function.

| Parameter | Meaning |
|---|---|
| `syncKey` | Which `sync_state` row belongs to this listener |
| `baseQuery` | The normal Firestore query (collection and filters) |
| `onUpsert` | Save a new or changed document to Room |
| `onDelete` | Remove a document from Room by id |

### Step 1: decide what to ask for
```kotlin
val lastSync = syncStateDao.getLastSync(syncKey)
val query = if (lastSync == null) baseQuery                     // full fetch
            else baseQuery.whereGreaterThanOrEqualTo(
                     "lastUpdated", Timestamp(Date(lastSync)))  // only changes
```
`>=` (not `>`) so a document saved in the same millisecond is never skipped. It re-reads about 1 document per launch, which is harmless because Room upserts.

### Step 2: listen and update Room
```kotlin
val isGone = change.type == DocumentChange.Type.REMOVED ||
             doc.getBoolean("deleted") == true
if (isGone) onDelete(doc.id) else onUpsert(doc)
```
`getBoolean("deleted")` reads one field by name from the raw document. It returns `null` for old documents without the field, and `== true` treats that as "not deleted". The field is read by name because the helper is shared by duties and applications, so it can't convert to one specific model class.

### Step 3: save the new sync time (server data only)
```kotlin
if (!snapshots.metadata.isFromCache) {
    val newest = snapshots.documents
        .filter { !it.metadata.hasPendingWrites() }
        .mapNotNull { it.getTimestamp("lastUpdated")?.toDate()?.time }
        .maxOrNull()
    if (newest != null) {
        val saved = syncStateDao.getLastSync(syncKey)
        if (saved == null || newest > saved) syncStateDao.save(SyncStateEntity(syncKey, newest))
    }
}
```
- **`isFromCache`:** only trust answers confirmed by the server (see section 7).
- **`hasPendingWrites`:** skip this phone's own writes the server hasn't confirmed yet. They don't have a real server time yet.
- **`getTimestamp(...)?.toDate()?.time`:** Firestore `Timestamp` → `Date` → `Long` millis, the type Room stores.
- **`.maxOrNull()`:** the biggest time in the list, or `null` if no document has `lastUpdated`.
- **`newest > saved`:** the time only moves forward, never backwards.
- `getLastSync` is read again because the listener stays open all session. The `lastSync` from Step 1 is out of date after the first save.

### Step 4: clean up
`awaitClose { registration.remove() }` removes the Firestore listener when the Flow is cancelled (logout, ViewModel cleared).

---

## 7. Firestore's own cache and `MetadataChanges.INCLUDE`

There are **two** local copies on the phone:

| Copy | Managed by | Cleared on logout / destructive migration? |
|---|---|---|
| Room | our code | Yes |
| Firestore cache | Firestore library, automatically | No |

When a listener starts, Firestore answers **twice**:

1. **Instantly from its own phone copy** (`fromCache=true`). Free, and only there so the screen isn't empty.
2. **Then from the server** (`fromCache=false`), but only if something is different.

**Why `MetadataChanges.INCLUDE`:** if the server's answer is identical to the phone copy, Firestore only flips a flag ("now confirmed by the server") without changing any data. By default the listener isn't called for flag-only changes, so Step 3 never ran and the duties listener did a full fetch every launch.

```kotlin
query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshots, exception -> ... }
```

Analogy: WhatsApp ticks. The message text (data) stays the same; only the tick (metadata) changes from sent to delivered. `INCLUDE` means "also tell me when only the tick changes". Flag-only calls have 0 `documentChanges`, so they do nothing in Room; only Step 3 runs.

**Why keep Room if Firestore has a cache?** The Firestore cache can be evicted (size limit about 100 MB). "Only changes" sync needs a complete local copy that never disappears on its own. Room also allows SQL joins (`observeAppliedDuties`) and full control over clearing and optimistic updates.

---

## 8. Reading the logs (`Firestore Sync` tag)

| Log | Meaning |
|---|---|
| `<key>: first sync, full fetch` | No saved time, so the query has no `lastUpdated` filter |
| `<key>: only changes since <millis>` | Saved time found, so only changed documents are fetched. Printed **once** per listener start, when the query is built |
| `<key>: N changes, fromCache=true` | Answer from the phone's Firestore copy |
| `<key>: N changes, fromCache=false` | Server-confirmed answer; the time is saved here |

- **"changes" means the difference from the previous answer of the same listener**, not the number of documents the server sent. `1 changes (cache)` followed by `0 changes (server)` means the server agreed with the phone copy.
- Lines can appear slightly out of order: each answer is processed in its own `launch(Dispatchers.IO)` and logged when it finishes. An answer with 0 changes finishes faster than one writing 13 rows.
- `0 changes` lines later in a session are usually the connection dropping or returning (the flag flipping), not new data.
- **Expected:** a listener whose documents **all** lack `lastUpdated` saves no time and keeps doing `first sync`. It fixes itself as soon as one document in it gets stamped (create, book or cancel through the app).

---

## 9. Admin history: `syncDutyHistoryOnce`

Admin screens (dashboard, volunteers) need past duties. These are fetched **once**, not on every launch.

- Called from `SessionSyncViewModel.startAdminSync()` with `beforeDate = startDate` (first day of the current month).
- If the `duties_history` row exists, it returns immediately ("History already loaded, skipping").
- Otherwise it fetches `duties where date < beforeDate` with `get(Source.SERVER)`. When offline this **fails** instead of returning an empty cache, so history is never wrongly marked as loaded.
- It saves non-deleted duties to Room, removes soft-deleted ones, then writes the `duties_history` row. The row's time value is never read; only its presence matters.

---

## 10. Logout

`NavGraph` → `onLogout` → `sessionSyncViewModel.clearSession()` → `stop()` + `dutyRepository.clearLocalSyncData()`:

```kotlin
override suspend fun clearLocalSyncData() {
    syncStateDao.clearAll()
    applicationDao.clearApplications()
}
```

Without this, the next user would inherit the previous user's sync times and skip their own full fetch. They would then be missing their data.

On the next login, every listener does a full fetch. Logcat shows `stop listener` for each running listener: 3 for admin (duties, applications, users), 2 for a volunteer. `Session sync stop called` appears twice (once from `clearSession`, once from `NavGraph` when the user becomes null), which is harmless.

---

## 11. Firestore composite indexes (created in the console, no code)

Queries that filter on **two different fields** need a composite index, created once in Firebase console → Firestore → Indexes → Composite → Structured index:

| Collection | Field 1 | Field 2 | Why |
|---|---|---|---|
| `duties` | `date` ↑ | `lastUpdated` ↑ | duty window + "changed since" |
| `applications` | `userID` ↑ | `lastUpdated` ↑ | one user's apps + "changed since" |

`applications_all` filters only on `lastUpdated`, so it needs no index. Without these indexes, the second launch fails with `FAILED_PRECONDITION: The query requires an index`. The full explanation is in the Notion note on Firestore indexes.

---

## 12. Old documents (created before this change)

No backfill is required:

- A full fetch has no `lastUpdated` filter, so old documents are included and saved to Room.
- An old document that never changes is already correct in Room.
- An old document edited through the app gets stamped and from then on behaves like a new one.

---

## 13. Room migration (development phase)

`DutyDatabase` is at **version 4** (the `sync_state` table was added). During development `AppModule` uses `.fallbackToDestructiveMigration(true)`, so the version bump wipes Room and it refills from Firestore. That's safe because Room and `sync_state` are wiped **together**, which forces a clean full fetch. Before release: remove the fallback and add real migrations (for example `MIGRATION_3_4` creating `sync_state`).

---

## 14. Rules for future code

1. **Every write** to `duties` or `applications` must set `lastUpdated = FieldValue.serverTimestamp()`, including scripts, Cloud Functions and manual console edits.
2. **Never hard-delete** duties or applications. Set `deleted = true` plus `lastUpdated`.
3. Any **new query combining two fields** needs a composite index.
4. Any **new listener** that should sync incrementally: use `syncedListener` with its own unique `syncKey`.
5. Any **one-shot `.get()`** on these collections must skip or remove documents with `deleted == true` (see `fetchDutiesForMonth`, `syncDutyHistoryOnce`).

---

## 15. Known gaps (not done yet)

| Gap | Effect | Fix later |
|---|---|---|
| **Scheduler** (`functions/src/index.ts`, `createDuties`, runs on the 25th) doesn't set `lastUpdated` / `deleted` | Next month's batch duties aren't seen by phones already in "only changes" mode until the 1st of the month (new window key → full fetch) | Add the server timestamp and `deleted: false` to the duty object. **Do this before release** |
| **Users listener** (`AuthRepositoryImpl.listenToUsers`) | Still does a full fetch every launch | Same pattern: add `lastUpdated` to user docs and use the sync-key approach |
| **Month change while the app stays open** | `startListener` returns early, so the window doesn't move until a restart | Restart the duty listener when the month changes |
| **Admin history edits** | Past duties edited after the one-time load aren't re-synced | Rare; acceptable for now |
| **Soft-deleted docs pile up in Firestore** | Small storage growth | Optional scheduled cleanup (for example, hard-delete `deleted == true` older than 30 days) |
| **Log order race** | Concurrent `launch(Dispatchers.IO)` per snapshot can finish out of order | Harmless in practice |
| **Release logging** | `Log.d` calls stay in release builds | Add an R8 `-assumenosideeffects` rule for `android.util.Log` at release time |
| **Firestore security rules** | Not set up yet | Before launch; cancel is now an **update**, not a delete |

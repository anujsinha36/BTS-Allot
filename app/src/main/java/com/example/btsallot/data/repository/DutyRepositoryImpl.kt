package com.example.btsallot.data.repository

import android.util.Log
import com.example.btsallot.data.mappers.toDomainDuty
import com.example.btsallot.data.mappers.toDutyApplication
import com.example.btsallot.data.mappers.toDutyApplicationEntity
import com.example.btsallot.data.mappers.toEntity
import com.example.btsallot.data.mappers.toFireStoreDuty
import com.example.btsallot.data.mappers.toFirestoreDutyApplication
import com.example.btsallot.data.mappers.toFirestoreDutyTemplate
import com.example.btsallot.domain.repository.DutyRepository
import com.example.btsallot.data.model.FirestoreDuty
import com.example.btsallot.data.model.FirestoreDutyApplication
import com.example.btsallot.data.room.application.ApplicationDao
import com.example.btsallot.data.room.duty.DutyDao
import com.example.btsallot.data.room.sync.SyncStateDao
import com.example.btsallot.data.room.sync.SyncStateEntity
import com.example.btsallot.domain.model.Duty
import com.example.btsallot.domain.model.DutyApplication
import com.example.btsallot.domain.model.DutyTemplate
import com.example.btsallot.domain.utils.OfflineException
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.Date
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds


class DutyRepositoryImpl @Inject constructor(
    private val dutyDao: DutyDao,
    private val applicationDao: ApplicationDao,
    private val firestoreDB: FirebaseFirestore,
    private val syncStateDao: SyncStateDao
) : DutyRepository {


    //Duties
    override suspend fun createDuty(duty: Duty): Result<Unit> {
        return try {
            val docId = "${duty.date}_${duty.meetingName.replace(" ", "_")}"
            val dutyWithID = duty.copy(id = docId)

            //Save to firestore
            firestoreDB.collection("duties").document(docId)
                .set(dutyWithID.toFireStoreDuty()).await()

            // 2. PROACTIVE CACHE: Save to Room immediately
            dutyDao.cacheDuties(listOf(dutyWithID.toEntity()))

            Log.d("RepoDubg", "duty successful")

            Result.success(Unit)
        }  catch (e: CancellationException) {
            throw e
        }
        catch (e: Exception) {
            Log.e("RepoDubg", e.message.toString())
            Result.failure(e)
        }
    }

    override suspend fun createTemplate(template: DutyTemplate): Result<Unit> {
        return try {
            val templateID = "${template.dayOfWeek}_${template.meetingName.replace(" ", "_")}"
            val templateDoc = firestoreDB.collection("templates").document(templateID)

            val templateWithID = template.copy(id = templateID).toFirestoreDutyTemplate()
            templateDoc.set(templateWithID).await()
            Log.d("RepoDubg", "template successfully created")

            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("RepoDubg", e.message.toString())
            Result.failure(e)

        }
    }

    //listener for firestore duties - also updating room
    override fun listenToDutyUpdates(startDate: String, endDate: String): Flow<Unit>
         {
            val windowKey = "duties_window_$startDate"
             val windowQuery = firestoreDB.collection("duties")
                 .whereGreaterThanOrEqualTo("date", startDate)
                 .whereLessThanOrEqualTo("date", endDate)

             return syncedListener(
                 syncKey = windowKey,
                 baseQuery = windowQuery,
                 onUpsert = { doc->
                     doc.toObject(FirestoreDuty::class.java)?.let {
                         dutyDao.cacheDuties(listOf(it.toEntity()))
                     }
                 },
                 onDelete = { id->
                     dutyDao.deleteDutyById(id)
                 }
             ).onStart { syncStateDao.deleteOldDutyWindows(windowKey) }
        }

    override fun getAllDuties(): Flow<List<Duty>> {
        return dutyDao.getAllDuties().map { entities ->
            entities.map { it.toDomainDuty() }
        }
    }

    //fetch duties from Room
    override fun observeDutiesByDate(
        start: String, end: String
    ): Flow<List<Duty>> {
        return dutyDao.observeDuties(start, end).map { entities ->
            entities.map { it.toDomainDuty() }
        }
    }

    override fun observeAppliedDuties(userId: String): Flow<List<Duty>> {
        return dutyDao.observeAppliedDuties(userId).map { entities ->
            entities.map { it.toDomainDuty() }
        }
    }

    override fun observeDutyById(dutyId: String): Flow<Duty?> {
        return dutyDao.observeDutyById(dutyId).map { entity ->
            entity?.toDomainDuty()
        }
    }

    override suspend fun getDutyById(dutyId: String): Result<Duty?> {
        return try {
            val duty = dutyDao.getDutyById(dutyId)?.toDomainDuty()
            Result.success(duty)
        } catch (e: CancellationException){
            throw e
        } catch (e: Exception){
            Result.failure(e)
        }
    }

    override suspend fun deleteDuty(dutyId: String): Result<Unit> {
        return try {
            // Delete remotely first, so a failed Firestore request does not remove
            // the only cached copy of the duty.
            firestoreDB.collection("duties").document(dutyId).update(
                mapOf(
                    "deleted" to true,
                    "lastUpdated" to FieldValue.serverTimestamp()
                )
            ).await()
            dutyDao.deleteDutyById(dutyId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("DutyRepo", "Failed to delete duty from Firestore", e)
            Result.failure(e)
        }
    }

    override suspend fun fetchDutiesForMonth(startDate: String, endDate: String): Result<Unit> {
        return try {
            val snapshot = firestoreDB.collection("duties")
                .whereGreaterThanOrEqualTo("date", startDate)
                .whereLessThanOrEqualTo("date", endDate)
                .get().await()
            snapshot.documents.forEach {document->
               if (document.getBoolean("deleted") == true){
                   dutyDao.deleteDutyById(document.id)
               }
                else{
                   document.toObject(FirestoreDuty::class.java)?.let {
                     dutyDao.cacheDuties(listOf(it.toEntity()))
                    }
               }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        }
        catch (e: Exception) {
            Log.e("RepoDubg", e.message.toString())
            Result.failure(e)
        }
    }

    override suspend fun syncDutyHistoryOnce(beforeDate: String): Result<Unit> {
        return try {
            if (syncStateDao.getLastSync(KEY_DUTY_HISTORY) != null){
                Log.d("Firestore Sync", "History already loaded, skipping")
                return Result.success(Unit)
            }
            // Source.SERVER: if offline this FAILS instead of returning an empty cache,
            // so we don't wrongly mark history as loaded.
            val snapshot = firestoreDB.collection("duties")
                .whereLessThan("date", beforeDate)
                .get(Source.SERVER).await()
            var documentCount = 0

            snapshot.documents.forEach { document ->
                if (document.getBoolean("deleted") == true){
                    dutyDao.deleteDutyById(document.id)
                }
                else{
                    document.toObject(FirestoreDuty::class.java)?.let {
                        dutyDao.cacheDuties(listOf(it.toEntity()))
                        documentCount++
                    }
                }
            }
            syncStateDao.save(SyncStateEntity(KEY_DUTY_HISTORY,
                System.currentTimeMillis())) // value is just a "done" marker
            Log.d("Firestore Sync", "History loaded: $documentCount duties")

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception){
            Log.e("DutyRepo", "Failed to load duty history", e)
            Result.failure(exception = e)
        }
    }

    override suspend fun clearLocalSyncData() {
        syncStateDao.clearAll()
        applicationDao.clearApplications()
    }


    //Applications
    override suspend fun createDutyApplication(application: DutyApplication): Result<Unit> {
        val applicationID = "${application.dutyId}_${application.userId.replace(" ", "_")}"

        // STEP 1: Optimistic Local Update (Room) - FAST & OFFLINE READY
        try {
            applicationDao.cacheApplications(application.toDutyApplicationEntity(applicationID))
            Log.d("RepoDubg", "Application created and cached successfully")

            //OPTIMISTIC UPDATE: Increment count in Room for instant UI feedback
            dutyDao.getDutyById(application.dutyId)?.let { cachedDuty ->
                val updatedDuty = cachedDuty.copy(
                    btsReservedCount = cachedDuty.btsReservedCount + 1
                )
                dutyDao.cacheDuties(listOf(updatedDuty))
            }

        } catch (e: Exception) {
            return Result.failure(e)
        }

        // STEP 2: Sync to Firebase (Remote)
        return try {
            val applicationDoc = firestoreDB.collection("applications").document(applicationID)
            val applicationToFirestore = application.toFirestoreDutyApplication()

            val dutyDoc = firestoreDB.collection("duties").document(application.dutyId)

            //create batch to ensure both firebase operations happen together
            val batch = firestoreDB.batch()
            batch.set(applicationDoc, applicationToFirestore)
            batch.update(dutyDoc, mapOf(
                "btsReservedCount" to FieldValue.increment(1),
                "lastUpdated" to FieldValue.serverTimestamp()
            ) )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        }
        catch (e: Exception) {
            revertLocalApplication(application, applicationID)
            Result.failure(e)
        }
    }

    override fun getAppliedDutyIds(userId: String): Flow<Set<String>> {
        return applicationDao.observeAppliedDutyIds(userId).map { it.toSet() }
    }

    override suspend fun deleteApplication(dutyId: String, userId: String): Result<Unit> {
        val applicationID =  "${dutyId}_${userId.replace(" ", "_")}"

        return try {
            // STEP 0 - Make sure the server is reachable BEFORE writing anything.
            // Source.SERVER skips Firestore's local cache, so it fails quickly when offline.
            // Because we never call commit() while offline, nothing gets queued and
            // Firestore's cache, the listener and Room all stay unchanged (the card stays visible).
            val serverSnapshot = withTimeout(5000L.milliseconds){
                firestoreDB.collection("applications")
                    .document(applicationID)
                    .get(Source.SERVER).await()
            }
            if(!serverSnapshot.exists() ||
                serverSnapshot.getBoolean("deleted") == true){
                applicationDao.deleteApplicationById(applicationID)
                return Result.success(Unit)
            }

            // 1. STEP 1: Sync to Firestore FIRST with a 5-second timeout
            withTimeout(5000L.milliseconds){
                val applicationDoc = firestoreDB.collection("applications")
                    .document(applicationID)

                val dutyDoc =  firestoreDB.collection("duties").document(dutyId)

                val batch = firestoreDB.batch()
                batch.update(applicationDoc, mapOf(
                    "deleted" to true,
                    "lastUpdated" to FieldValue.serverTimestamp()
                ))
                batch.update(dutyDoc, mapOf(
                    "btsReservedCount" to FieldValue.increment(-1),
                    "lastUpdated" to FieldValue.serverTimestamp()
                ))
                batch.commit().await()
            }

            // 2. STEP 2: Remote call succeeded -> Update local Room DB
            applicationDao.deleteApplicationById(applicationID)
            dutyDao.getDutyById(dutyId)?.let { cachedDuty ->
                val updatedDuty = cachedDuty.copy(
                    btsReservedCount = (cachedDuty.btsReservedCount - 1).coerceAtLeast(0)
                )
                dutyDao.cacheDuties(listOf(updatedDuty))
            }
            Result.success(Unit)
        }
        catch (e: CancellationException){
            if (e is TimeoutCancellationException) {
                Log.e("DutyRepo", "Delete application timed out", e)
                Result.failure(OfflineException(e))
            } else {
                throw e
            }
        }
        catch (e: FirebaseFirestoreException){
            Log.e("DutyRepo", "Firestore error while deleting application", e)
            if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                Result.failure(OfflineException(e))
            } else {
                Result.failure(e)
            }
        }
        catch (e: Exception){
            Log.e("DutyRepo", "Failed to delete application from Firestore", e)
            Result.failure(e)
        }
    }

    //listener for firestore applications and updating room
    override fun listenToUserApplications(userId: String): Flow<Unit> =
        syncedListener(
            syncKey = "applications_user_$userId",
            baseQuery =
                firestoreDB.collection("applications").whereEqualTo("userID",
                    userId),
            onUpsert = { doc -> cacheApplicationDoc(doc) },
            onDelete = { id ->
                applicationDao.deleteApplicationById(id) }
        )


    override fun observeApplicationsForDuty(dutyId: String): Flow<List<DutyApplication>> {
        return applicationDao.observeApplicationsForDuty(dutyId).map { entities ->
            entities.map { it.toDutyApplication()}
        }
    }

    override fun getAllApplications(): Flow<List<DutyApplication>> {
        return applicationDao.getAllApplications().map { entities ->
            entities.map { it.toDutyApplication() }
        }
    }
    override fun listenToApplications(): Flow<Unit> =
        syncedListener(
            syncKey = "applications_all",
            baseQuery = firestoreDB.collection("applications"),
            onUpsert = { doc -> cacheApplicationDoc(doc) },
            onDelete = { id ->
                applicationDao.deleteApplicationById(id) }
        )


    /**
     * syncedListener: shared Firestore → Room sync used by all listeners
     * (duties, all applications, one user's applications).
     *
     * GOAL
     * Don't download everything on every app launch. Download everything once,
     * then only what changed since the last sync.
     *
     * PARAMETERS
     * - syncKey   : name of this listener's row in the sync_state table,
     *               e.g. "applications_all". Each listener keeps its own last sync time.
     * - baseQuery : the normal Firestore query for this listener (which collection, which filters).
     * - onUpsert  : what to do with a new or changed document (save it to Room).
     * - onDelete  : what to do with a deleted document (remove it from Room).
     *
     * STEP 1: Decide what to ask Firestore for
     * Read the saved time for syncKey from Room.
     * - No saved time → first sync → use baseQuery as is (full fetch).
     * - Saved time    → add "lastUpdated >= saved time" → only changed documents.
     *
     * STEP 2: Listen and update Room
     * For every changed document in the snapshot:
     * - REMOVED (hard-deleted from the console) or deleted == true (soft delete) → onDelete
     * - Anything else (new or edited)                                         → onUpsert
     * The deleted field must be checked because a soft delete arrives as
     * MODIFIED (or ADDED), not REMOVED.
     *
     * STEP 3: Save the new sync time
     * Only when the snapshot came from the SERVER (not the phone's Firestore cache),
     * because cached data may be out of date.
     * - Take the biggest lastUpdated among the documents, skipping this phone's
     *   unconfirmed writes (hasPendingWrites).
     * - Save it only if it's newer than the saved time; the time only moves forward.
     * Next launch, STEP 1 uses this time.
     *
     * STEP 4: Clean up
     * When the Flow is cancelled (logout, ViewModel cleared), awaitClose removes the
     * Firestore listener.
     *
     * REQUIREMENTS FOR THIS TO WORK
     * - Every write to duties/applications must set lastUpdated = server timestamp.
     *   Otherwise other phones never see that change.
     * - Deletes must be soft deletes (deleted = true + lastUpdated), not real deletes.
     */
    private fun syncedListener(syncKey: String,
                               baseQuery: Query, //firestore Query
                               onUpsert: suspend (DocumentSnapshot) -> Unit,
                               onDelete: suspend (String) -> Unit
                               //how to decide type of this upsert & del params
    ): Flow<Unit> = callbackFlow{
        val lastSync = syncStateDao.getLastSync(syncKey = syncKey)

        val query = if(lastSync == null){
            Log.d("Firestore Sync", "$syncKey: first sync, full fetch")
            baseQuery
        }
        else {
            Log.d("Firestore Sync", "$syncKey: only changes since$lastSync")
            baseQuery.whereGreaterThanOrEqualTo("lastUpdated",
                Timestamp(Date(lastSync)))
        }
        val registration = query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshots, exception ->
            if (exception != null){
                close(exception)
                return@addSnapshotListener
            }
            if (snapshots == null) return@addSnapshotListener


            launch(Dispatchers.IO) {
                try {
                    snapshots.documentChanges.forEach { change ->
                        val doc = change.document
                        val isGone = change.type == DocumentChange.Type.REMOVED
                                || doc.getBoolean("deleted") == true

                        if (isGone) onDelete(doc.id) else onUpsert(doc)
                    }
                    Log.d("Firestore Sync", "$syncKey:${snapshots.documentChanges.size} changes, " +
                            "fromCache=${snapshots.metadata.isFromCache}")

                    if (!snapshots.metadata.isFromCache){
                        val newest = snapshots.documents.filter {
                            !it.metadata.hasPendingWrites()
                        }.mapNotNull {
                            it.getTimestamp("lastUpdated")?.toDate()?.time }
                            .maxOrNull() // takes the max value from the list
                        if (newest != null){
                            val saved = syncStateDao.getLastSync(syncKey)
                            if (saved == null || newest > saved){
                                syncStateDao.save(SyncStateEntity(syncKey = syncKey,
                                    lastSyncMillis = newest))
                            }
                        }
                    }
                }catch (e: Exception){
                    Log.e("DutyRepo", "$syncKey: failed to sync changes", e)
                }
            }
        }
        awaitClose {
            Log.d("Firestore Sync", "$syncKey: stop listener")
            registration.remove()
        }
    }

    private suspend fun cacheApplicationDoc(doc: DocumentSnapshot){
        doc.toObject(FirestoreDutyApplication::class.java)?.let { application ->
            applicationDao.cacheApplications(application.toDutyApplicationEntity(doc.id))
        }
    }

    private suspend fun revertLocalApplication(
        application: DutyApplication,
        applicationId: String
    ) {
        try {
            // 1. Remove the application record from Room
            applicationDao.deleteApplicationById(applicationId)

            // 2. Rollback (decrement) the reserved count in Room
            dutyDao.getDutyById(application.dutyId)?.let { cachedDuty ->
                val updatedCount = (cachedDuty.btsReservedCount - 1).coerceAtLeast(0)
                val updatedDuty = cachedDuty.copy(btsReservedCount = updatedCount)
                dutyDao.cacheDuties(listOf(updatedDuty))
            }

            Log.d(
                "RepoDebug",
                "Successfully reverted local application for duty: ${application.dutyId}"
            )
        } catch (e: Exception) {
            Log.e("RepoDebug", "Failed to revert local application: ${e.message}")
        }
    }

    companion object {
        private const val KEY_DUTY_HISTORY = "duties_history"
    }

}

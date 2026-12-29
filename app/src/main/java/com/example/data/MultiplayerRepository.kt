package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

class MultiplayerRepository(private val appContext: Context) {
    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    }

    private fun requireUserId(): String {
        return Firebase.auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to access online lobbies.")
    }

    fun observeProfile(userId: String): Flow<Result<PlayerProfile?>> = callbackFlow {
        val currentUid = Firebase.auth.currentUser?.uid
        if (currentUid == null || currentUid != userId) {
            trySend(Result.success(null))
            close()
            return@callbackFlow
        }
        val docRef = db.collection(USERS_COLLECTION).document(userId)
        val listener = docRef.addSnapshotListener { snapshot, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.GET, "$USERS_COLLECTION/$userId")
                trySend(Result.failure(error))
                return@addSnapshotListener
            }
            if (snapshot == null || !snapshot.exists()) {
                trySend(Result.success(null))
                return@addSnapshotListener
            }
            val profile = snapshot.toObject(
                PlayerProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
            trySend(Result.success(profile))
        }
        awaitClose { listener.remove() }
    }

    suspend fun upsertOwnProfile(
        callsign: String,
        region: MatchRegion,
        selectedFighterId: String,
    ): Result<PlayerProfile> {
        val cleanCallsign = callsign.trim().take(18).ifBlank { "StrikerZero" }
        val cleanFighter = GameCatalog.fighterById(selectedFighterId).id
        return try {
            val uid = requireUserId()
            val docRef = db.collection(USERS_COLLECTION).document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val createPayload = hashMapOf<String, Any>(
                    "userId" to uid,
                    "callsign" to cleanCallsign,
                    "region" to region.name,
                    "selectedFighterId" to cleanFighter,
                    "wins" to 0,
                    "losses" to 0,
                    "rating" to 1000,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = hashMapOf<String, Any>(
                    "callsign" to cleanCallsign,
                    "region" to region.name,
                    "selectedFighterId" to cleanFighter,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            }
            val fresh = docRef.get().await().toObject(
                PlayerProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ) ?: PlayerProfile(
                id = uid,
                userId = uid,
                callsign = cleanCallsign,
                region = region.name,
                selectedFighterId = cleanFighter,
            )
            Result.success(fresh)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "$USERS_COLLECTION/${Firebase.auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    fun observeOpenLobbies(region: MatchRegion): Flow<Result<List<MatchLobby>>> = callbackFlow {
        if (Firebase.auth.currentUser == null) {
            trySend(Result.success(emptyList()))
            close()
            return@callbackFlow
        }
        val query = db.collection(LOBBIES_COLLECTION)
            .whereEqualTo("status", LobbyStatus.WAITING.name)
            .whereEqualTo("region", region.name)
            .limit(25)

        val listener = query.addSnapshotListener { snapshots, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.LIST, LOBBIES_COLLECTION)
                trySend(Result.failure(error))
                return@addSnapshotListener
            }
            val lobbies = snapshots?.documents
                ?.mapNotNull {
                    it.toObject(
                        MatchLobby::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                ?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                .orEmpty()
            trySend(Result.success(lobbies))
        }
        awaitClose { listener.remove() }
    }

    fun observeMyLobbies(userId: String): Flow<Result<List<MatchLobby>>> = callbackFlow {
        val currentUid = Firebase.auth.currentUser?.uid
        if (currentUid == null || currentUid != userId) {
            trySend(Result.success(emptyList()))
            close()
            return@callbackFlow
        }
        val query = db.collection(LOBBIES_COLLECTION)
            .whereArrayContains("memberUids", userId)
            .limit(20)

        val listener = query.addSnapshotListener { snapshots, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.LIST, LOBBIES_COLLECTION)
                trySend(Result.failure(error))
                return@addSnapshotListener
            }
            val lobbies = snapshots?.documents
                ?.mapNotNull {
                    it.toObject(
                        MatchLobby::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                ?.sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                .orEmpty()
            trySend(Result.success(lobbies))
        }
        awaitClose { listener.remove() }
    }

    suspend fun createLobby(
        callsign: String,
        fighterId: String,
        region: MatchRegion,
    ): Result<String> {
        val cleanCallsign = callsign.trim().take(18).ifBlank { "StrikerZero" }
        val cleanFighter = GameCatalog.fighterById(fighterId).id
        val lobbyId = "lob_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        return try {
            val uid = requireUserId()
            val payload = hashMapOf<String, Any?>(
                "hostUid" to uid,
                "hostCallsign" to cleanCallsign,
                "hostFighterId" to cleanFighter,
                "region" to region.name,
                "status" to LobbyStatus.WAITING.name,
                "guestUid" to null,
                "guestCallsign" to null,
                "guestFighterId" to null,
                "memberUids" to listOf(uid),
                "serverEndpoint" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(LOBBIES_COLLECTION).document(lobbyId).set(payload).await()
            Result.success(lobbyId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "$LOBBIES_COLLECTION/$lobbyId")
            Result.failure(e)
        }
    }

    suspend fun joinLobby(
        lobby: MatchLobby,
        guestCallsign: String,
        guestFighterId: String,
    ): Result<Unit> {
        val cleanCallsign = guestCallsign.trim().take(18).ifBlank { "StrikerZero" }
        val cleanFighter = GameCatalog.fighterById(guestFighterId).id
        return try {
            val uid = requireUserId()
            if (lobby.hostUid == uid) {
                return Result.failure(IllegalStateException("You cannot join your own lobby."))
            }
            val payload = hashMapOf<String, Any>(
                "guestUid" to uid,
                "guestCallsign" to cleanCallsign,
                "guestFighterId" to cleanFighter,
                "memberUids" to listOf(lobby.hostUid, uid),
                "status" to LobbyStatus.MATCHED.name,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(LOBBIES_COLLECTION).document(lobby.id).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$LOBBIES_COLLECTION/${lobby.id}")
            Result.failure(e)
        }
    }

    suspend fun updateLobbyServerEndpoint(
        lobbyId: String,
        serverEndpoint: String,
    ): Result<Unit> {
        val cleanEndpoint = serverEndpoint.trim()
        if (cleanEndpoint.isNotEmpty() && !WSS_REGEX.matches(cleanEndpoint)) {
            return Result.failure(
                IllegalArgumentException("Server endpoint must start with wss:// (or leave blank)."),
            )
        }
        return try {
            requireUserId()
            val payload = hashMapOf<String, Any>(
                "serverEndpoint" to cleanEndpoint,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(LOBBIES_COLLECTION).document(lobbyId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$LOBBIES_COLLECTION/$lobbyId")
            Result.failure(e)
        }
    }

    suspend fun cancelLobby(lobbyId: String): Result<Unit> {
        return try {
            requireUserId()
            val payload = hashMapOf<String, Any>(
                "status" to LobbyStatus.CANCELLED.name,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(LOBBIES_COLLECTION).document(lobbyId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$LOBBIES_COLLECTION/$lobbyId")
            Result.failure(e)
        }
    }

    suspend fun deleteLobby(lobbyId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection(LOBBIES_COLLECTION).document(lobbyId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "$LOBBIES_COLLECTION/$lobbyId")
            Result.failure(e)
        }
    }

    companion object {
        private const val USERS_COLLECTION = "users"
        private const val LOBBIES_COLLECTION = "lobbies"
        val WSS_REGEX = Regex("^wss://[a-zA-Z0-9.-]+(:[0-9]{1,5})?(/.*)?$")
    }
}

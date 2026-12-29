package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class LobbyStatus(val label: String) {
    WAITING("WAITING"),
    MATCHED("MATCHED"),
    CANCELLED("CANCELLED"),
    COMPLETED("COMPLETED");

    companion object {
        fun fromRaw(raw: String): LobbyStatus =
            entries.firstOrNull { it.name == raw } ?: WAITING
    }
}

@Keep
@IgnoreExtraProperties
data class PlayerProfile(
    @DocumentId
    val id: String = "",
    val userId: String = "",
    val callsign: String = "StrikerZero",
    val region: String = MatchRegion.ASIA_SE.name,
    val selectedFighterId: String = "kairo",
    val wins: Int = 0,
    val losses: Int = 0,
    val rating: Int = 1000,
    @ServerTimestamp
    val createdAt: Timestamp? = null,
    @ServerTimestamp
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MatchLobby(
    @DocumentId
    val id: String = "",
    val hostUid: String = "",
    val hostCallsign: String = "",
    val hostFighterId: String = "kairo",
    val region: String = MatchRegion.ASIA_SE.name,
    val status: String = LobbyStatus.WAITING.name,
    val guestUid: String? = null,
    val guestCallsign: String? = null,
    val guestFighterId: String? = null,
    val memberUids: List<String> = emptyList(),
    val serverEndpoint: String? = null,
    @ServerTimestamp
    val createdAt: Timestamp? = null,
    @ServerTimestamp
    val updatedAt: Timestamp? = null,
) {
    val parsedStatus: LobbyStatus
        get() = LobbyStatus.fromRaw(status)

    val parsedRegion: MatchRegion
        get() = MatchRegion.entries.firstOrNull { it.name == region } ?: MatchRegion.ASIA_SE
}

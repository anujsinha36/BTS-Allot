package com.example.btsallot.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.ServerTimestamp

data class FirestoreDutyApplication(
    val dutyId: String = "",
    val userID: String = "",
    val userName: String = "",
    @ServerTimestamp //firestore fills in server time on .set()
    val lastUpdated: Timestamp? = null,
    val deleted: Boolean = false
)

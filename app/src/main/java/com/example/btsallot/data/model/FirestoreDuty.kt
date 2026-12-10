package com.example.btsallot.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.ServerTimestamp

data class FirestoreDuty(
    val id: String = "",
    val date: String = "",
    val btsReservedCount: Int = 0,
    val duty: DutyForm = DutyForm(),
    @ServerTimestamp //firestore fills in server time on .set()
    val lastUpdated: Timestamp? = null,
    val deleted: Boolean = false
)

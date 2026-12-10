package com.example.btsallot.data.model

import com.example.btsallot.domain.model.UserRoles

data class FirestoreUser(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val role: String = UserRoles.BTS,
    val photoUrl: String? = null
)

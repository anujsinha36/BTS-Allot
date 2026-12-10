package com.example.btsallot.domain.utils

class OfflineException(cause: Throwable? = null) :
        Exception("No internet connect", cause)
package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

data class FirestoreErrorInfo(
    val error: String,
    val operationType: String,
    val path: String?,
    val userId: String?,
    val hasAuthenticatedUser: Boolean,
) {
    fun toJsonString(): String = JSONObject().apply {
        put("error", error)
        put("operationType", operationType)
        put("path", path ?: JSONObject.NULL)
        put("userId", userId ?: JSONObject.NULL)
        put("hasAuthenticatedUser", hasAuthenticatedUser)
    }.toString()
}

fun handleFirestoreError(
    error: Throwable,
    operationType: OperationType,
    path: String?,
) {
    val currentUser = try {
        Firebase.auth.currentUser
    } catch (_: Throwable) {
        null
    }
    val info = FirestoreErrorInfo(
        error = error.message ?: error.javaClass.simpleName,
        operationType = operationType.value,
        path = path,
        userId = currentUser?.uid,
        hasAuthenticatedUser = currentUser != null,
    )
    Log.e("FirestoreError", info.toJsonString(), error)
}

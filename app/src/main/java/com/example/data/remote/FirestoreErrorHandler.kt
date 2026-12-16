package com.example.data.remote

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "FirestoreError"

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE
}

fun handleFirestoreError(
    error: Exception,
    operationType: OperationType,
    path: String?
) {
    val auth = runCatching { Firebase.auth }.getOrNull()
    val user = auth?.currentUser
    val providers = JSONArray().apply {
        user?.providerData?.forEach { profile ->
            put(
                JSONObject().apply {
                    put("providerId", profile.providerId)
                    put("uid", profile.uid)
                    put("displayName", profile.displayName.orEmpty())
                }
            )
        }
    }
    val payload = JSONObject().apply {
        put("error", error.localizedMessage ?: error.message ?: "Unknown Firestore error")
        put("operationType", operationType.name.lowercase())
        put("path", path.orEmpty())
        put(
            "authInfo",
            JSONObject().apply {
                put("userId", user?.uid.orEmpty())
                put("email", user?.email.orEmpty())
                put("emailVerified", user?.isEmailVerified ?: false)
                put("providerInfo", providers)
            }
        )
    }
    Log.e(TAG, "Firestore Error: $payload", error)
}

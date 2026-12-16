package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.domain.model.CreditPricing
import com.example.domain.model.CreditTransaction
import com.example.domain.model.UserWallet
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class CreditWalletRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun todayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun observeWallet(userId: String): Flow<UserWallet?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObject(
                    UserWallet::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }

    fun observeTransactions(userId: String): Flow<List<CreditTransaction>> =
        db.collection("users").document(userId)
            .collection("credit_transactions")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    CreditTransaction::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun ensureDailyWalletInitialized(user: FirebaseUser): Result<UserWallet> = try {
        val currentUid = auth.currentUser?.uid
            ?: error("Please sign in with Google to access daily credits.")
        check(currentUid == user.uid) { "Signed-in account changed." }

        val today = todayDateKey()
        val userDocRef = db.collection("users").document(user.uid)
        val safeEmail = user.email.orEmpty().take(200)
        val safeName = (user.displayName ?: user.email?.substringBefore('@') ?: "Creator").take(120)
        val safePhoto = user.photoUrl?.toString().orEmpty().take(500)

        val wallet = db.runTransaction { transaction ->
            val snap = transaction.get(userDocRef)
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to user.uid,
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "photoUrl" to safePhoto,
                    "dailyLimit" to CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                    "remainingCredits" to CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                    "lastResetDate" to today,
                    "totalCreditsSpent" to 0L,
                    "totalVideosCreated" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                transaction.set(userDocRef, payload)

                val txRef = userDocRef.collection("credit_transactions").document(UUID.randomUUID().toString())
                transaction.set(
                    txRef,
                    mapOf(
                        "userId" to user.uid,
                        "title" to "Welcome Daily Credit Grant",
                        "creditDelta" to CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                        "usdEquivalent" to CreditPricing.DAILY_CREDIT_LIMIT.toDouble(),
                        "txType" to "DAILY_GRANT",
                        "durationLabel" to "Daily 100",
                        "balanceAfter" to CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                UserWallet(
                    id = user.uid,
                    userId = user.uid,
                    email = safeEmail,
                    displayName = safeName,
                    photoUrl = safePhoto,
                    dailyLimit = CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                    remainingCredits = CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                    lastResetDate = today
                )
            } else {
                val existingReset = snap.getString("lastResetDate").orEmpty()
                val existingCredits = (snap.getLong("remainingCredits") ?: 0L).coerceIn(0L, 100L)
                val existingSpent = (snap.getLong("totalCreditsSpent") ?: 0L).coerceAtLeast(0L)
                val existingVideos = (snap.getLong("totalVideosCreated") ?: 0L).coerceAtLeast(0L)

                if (existingReset != today) {
                    transaction.update(
                        userDocRef,
                        mapOf(
                            "email" to safeEmail,
                            "displayName" to safeName,
                            "photoUrl" to safePhoto,
                            "dailyLimit" to CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                            "remainingCredits" to CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                            "lastResetDate" to today,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val txRef = userDocRef.collection("credit_transactions").document(UUID.randomUUID().toString())
                    transaction.set(
                        txRef,
                        mapOf(
                            "userId" to user.uid,
                            "title" to "Daily 100 Credit Reset ($today)",
                            "creditDelta" to CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                            "usdEquivalent" to 0.0,
                            "txType" to "DAILY_GRANT",
                            "durationLabel" to "Daily 100",
                            "balanceAfter" to CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                    UserWallet(
                        id = user.uid,
                        userId = user.uid,
                        email = safeEmail,
                        displayName = safeName,
                        photoUrl = safePhoto,
                        dailyLimit = CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                        remainingCredits = CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                        lastResetDate = today,
                        totalCreditsSpent = existingSpent,
                        totalVideosCreated = existingVideos
                    )
                } else {
                    if (snap.getString("email") != safeEmail || snap.getString("displayName") != safeName) {
                        transaction.update(
                            userDocRef,
                            mapOf(
                                "email" to safeEmail,
                                "displayName" to safeName,
                                "photoUrl" to safePhoto,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    UserWallet(
                        id = user.uid,
                        userId = user.uid,
                        email = safeEmail,
                        displayName = safeName,
                        photoUrl = safePhoto,
                        dailyLimit = CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                        remainingCredits = existingCredits,
                        lastResetDate = existingReset,
                        totalCreditsSpent = existingSpent,
                        totalVideosCreated = existingVideos
                    )
                }
            }
        }.await()

        Result.success(wallet)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "users/${user.uid}")
        Result.failure(e)
    }

    suspend fun spendCreditsForVideo(
        userId: String,
        title: String,
        creditCost: Int,
        durationLabel: String
    ): Result<Int> = try {
        val currentUid = auth.currentUser?.uid
            ?: error("Please sign in with Google before generating videos.")
        check(currentUid == userId) { "Signed-in account changed." }
        require(creditCost in 1..25) { "Credit cost must be between 1 and 25." }

        val today = todayDateKey()
        val userDocRef = db.collection("users").document(userId)

        val newBalance = db.runTransaction { transaction ->
            val snap = transaction.get(userDocRef)
            val currentRemaining = if (!snap.exists() || snap.getString("lastResetDate") != today) {
                CreditPricing.DAILY_CREDIT_LIMIT
            } else {
                (snap.getLong("remainingCredits") ?: 0L).toInt().coerceIn(0, CreditPricing.DAILY_CREDIT_LIMIT)
            }

            if (currentRemaining < creditCost) {
                throw InsufficientCreditsException(
                    required = creditCost,
                    available = currentRemaining
                )
            }

            val updatedBalance = currentRemaining - creditCost
            val prevSpent = if (snap.exists()) (snap.getLong("totalCreditsSpent") ?: 0L) else 0L
            val prevVideos = if (snap.exists()) (snap.getLong("totalVideosCreated") ?: 0L) else 0L

            if (!snap.exists()) {
                val user = auth.currentUser
                transaction.set(
                    userDocRef,
                    mapOf(
                        "userId" to userId,
                        "email" to (user?.email.orEmpty().take(200)),
                        "displayName" to ((user?.displayName ?: "Creator").take(120)),
                        "photoUrl" to (user?.photoUrl?.toString().orEmpty().take(500)),
                        "dailyLimit" to CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                        "remainingCredits" to updatedBalance.toLong(),
                        "lastResetDate" to today,
                        "totalCreditsSpent" to creditCost.toLong(),
                        "totalVideosCreated" to 1L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                transaction.update(
                    userDocRef,
                    mapOf(
                        "dailyLimit" to CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
                        "remainingCredits" to updatedBalance.toLong(),
                        "lastResetDate" to today,
                        "totalCreditsSpent" to (prevSpent + creditCost.toLong()),
                        "totalVideosCreated" to (prevVideos + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val txRef = userDocRef.collection("credit_transactions").document(UUID.randomUUID().toString())
            transaction.set(
                txRef,
                mapOf(
                    "userId" to userId,
                    "title" to title.trim().ifBlank { "Video Project" }.take(140),
                    "creditDelta" to (-creditCost).toLong(),
                    "usdEquivalent" to 0.0,
                    "txType" to "VIDEO_SPEND",
                    "durationLabel" to durationLabel.take(40),
                    "balanceAfter" to updatedBalance.toLong(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            updatedBalance
        }.await()

        Result.success(newBalance)
    } catch (e: CancellationException) {
        throw e
    } catch (e: InsufficientCreditsException) {
        Result.failure(e)
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "users/$userId")
        Result.failure(e)
    }

    suspend fun refundCreditsForFailure(
        userId: String,
        title: String,
        creditAmount: Int,
        durationLabel: String
    ): Result<Int> = try {
        val currentUid = auth.currentUser?.uid ?: error("User signed out before refund.")
        check(currentUid == userId) { "Signed-in account changed." }
        require(creditAmount in 1..25)

        val userDocRef = db.collection("users").document(userId)
        val restored = db.runTransaction { transaction ->
            val snap = transaction.get(userDocRef)
            if (!snap.exists()) return@runTransaction 0
            val currentRemaining = (snap.getLong("remainingCredits") ?: 0L).toInt()
            val newBalance = (currentRemaining + creditAmount).coerceAtMost(CreditPricing.DAILY_CREDIT_LIMIT)
            val prevSpent = (snap.getLong("totalCreditsSpent") ?: 0L)
            val prevVideos = (snap.getLong("totalVideosCreated") ?: 0L)

            transaction.update(
                userDocRef,
                mapOf(
                    "remainingCredits" to newBalance.toLong(),
                    "totalCreditsSpent" to (prevSpent - creditAmount.toLong()).coerceAtLeast(0L),
                    "totalVideosCreated" to (prevVideos - 1L).coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val txRef = userDocRef.collection("credit_transactions").document(UUID.randomUUID().toString())
            transaction.set(
                txRef,
                mapOf(
                    "userId" to userId,
                    "title" to "Refund: ${title.trim().take(125)}",
                    "creditDelta" to creditAmount.toLong(),
                    "usdEquivalent" to 0.0,
                    "txType" to "REFUND",
                    "durationLabel" to durationLabel.take(40),
                    "balanceAfter" to newBalance.toLong(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            newBalance
        }.await()
        Result.success(restored)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/$userId")
        Result.failure(e)
    }
}

class InsufficientCreditsException(
    val required: Int,
    val available: Int
) : IllegalStateException(
    "Not enough free daily credits: needs $required Free Credits, you have $available / ${CreditPricing.DAILY_CREDIT_LIMIT} Free Credits left today (resets daily at 00:00, no payment required)."
)

package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object CreditPricing {
    const val DAILY_CREDIT_LIMIT = 100
    const val TEN_SEC_CREDIT_COST = 1

    fun costForDuration(duration: VideoDurationOption): Int = when (duration) {
        VideoDurationOption.MIN_1 -> 1
        VideoDurationOption.MIN_5 -> 4
        VideoDurationOption.MIN_10 -> 8
        VideoDurationOption.MIN_15 -> 13
        VideoDurationOption.MIN_20 -> 17
        VideoDurationOption.MIN_30 -> 25
    }

    fun formatFreeCreditLabel(credits: Int): String = "$credits Free Credits"
}

@Keep
@IgnoreExtraProperties
data class UserWallet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val dailyLimit: Long = CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
    val remainingCredits: Long = CreditPricing.DAILY_CREDIT_LIMIT.toLong(),
    val lastResetDate: String = "",
    val totalCreditsSpent: Long = 0L,
    val totalVideosCreated: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CreditTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val creditDelta: Long = 0L,
    val usdEquivalent: Double = 0.0,
    val txType: String = "VIDEO_SPEND",
    val durationLabel: String = "",
    val balanceAfter: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

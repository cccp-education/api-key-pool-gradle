package com.cheroliv.graphify.apikey

import graphify.apikey.ApiKeyEntry

public class QuotaTracker {
    private val usageCounts = mutableMapOf<String, Long>()

    public fun trackUsage(entryId: String) {
        usageCounts[entryId] = (usageCounts[entryId] ?: 0) + 1
    }

    public fun getUsage(entryId: String): Long = usageCounts[entryId] ?: 0

    public fun isQuotaExceeded(entry: ApiKeyEntry): Boolean {
        val quota = entry.quota
        val currentUsage = usageCounts[entry.id] ?: 0
        val threshold = (quota.limitValue * quota.thresholdPercent) / 100
        return currentUsage >= threshold
    }

    public fun reset(entryId: String) {
        usageCounts[entryId] = 0
    }

    public fun resetAll() {
        usageCounts.clear()
    }

    public fun getUsagePercentage(entry: ApiKeyEntry): Double {
        val currentUsage = usageCounts[entry.id] ?: 0
        val percentage = (currentUsage.toDouble() / entry.quota.limitValue) * 100.0
        return percentage.coerceIn(0.0, 100.0)
    }
}

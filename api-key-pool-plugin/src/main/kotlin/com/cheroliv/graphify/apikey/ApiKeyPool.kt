package com.cheroliv.graphify.apikey

import graphify.apikey.ApiKeyEntry
import graphify.apikey.AuditLogEntry
import java.util.concurrent.atomic.AtomicInteger

/**
 * CHE-I18N-22 US-8 — the pool is shared across concurrent translation workers
 * (bakery drives up to one worker per healthy Ollama port). The round-robin
 * cursor is an [AtomicInteger] so a concurrent `getNextKey` can never observe a
 * stale index and hand the same port to two workers — which would pile load on
 * one instance while the rest of the pool idles.
 */
public class ApiKeyPool(
    private val entries: List<ApiKeyEntry>,
    private val rotationStrategy: RotationStrategy = RotationStrategy.ROUND_ROBIN,
    private val fallbackEnabled: Boolean = true,
    autoResetEnabled: Boolean = true,
    auditEnabled: Boolean = true,
) {
    private val currentIndex = AtomicInteger(0)
    private val tracker: QuotaTracker = QuotaTracker()
    private val resetManager: QuotaResetManager = QuotaResetManager(tracker, autoResetEnabled)
    private val auditLogger: QuotaAuditLogger = QuotaAuditLogger(auditEnabled)

    init {
        entries.forEach { entry ->
            tracker.getUsage(entry.id)
        }
    }

    public fun getNextKey(): ApiKeyEntry {
        if (entries.isEmpty()) {
            throw IllegalStateException("API Key Pool is empty")
        }

        val selectedEntry =
            when (rotationStrategy) {
                RotationStrategy.ROUND_ROBIN -> getNextRoundRobin()
                RotationStrategy.LEAST_USED -> getNextLeastUsed()
                RotationStrategy.WEIGHTED -> getNextWeighted()
                RotationStrategy.SMART -> getNextSmart()
            }

        tracker.trackUsage(selectedEntry.id)
        val usageCount = tracker.getUsage(selectedEntry.id)
        auditLogger.logUsage(selectedEntry, usageCount)

        if (tracker.isQuotaExceeded(selectedEntry)) {
            auditLogger.logQuotaExceeded(selectedEntry, usageCount)
            if (resetManager.checkAndReset(selectedEntry)) {
                auditLogger.logReset(selectedEntry.id, resetManager.getResetCount(selectedEntry.id), false)
            }
        }

        return selectedEntry
    }

    private fun getNextRoundRobin(): ApiKeyEntry {
        val index = currentIndex.getAndUpdate { (it + 1) % entries.size }
        return entries[index % entries.size]
    }

    private fun getNextLeastUsed(): ApiKeyEntry =
        entries.minByOrNull { entry ->
            tracker.getUsage(entry.id)
        } ?: entries.first()

    private fun getNextWeighted(): ApiKeyEntry {
        val totalWeight = entries.sumOf { it.metadata["weight"]?.toDoubleOrNull() ?: 1.0 }
        if (totalWeight <= 0.0) return entries.first()

        val pointer = Math.random() * totalWeight
        var cumulative = 0.0
        for (entry in entries) {
            cumulative += entry.metadata["weight"]?.toDoubleOrNull() ?: 1.0
            if (pointer <= cumulative) return entry
        }
        return entries.last()
    }

    private fun getNextSmart(): ApiKeyEntry {
        val available = entries.filter { !tracker.isQuotaExceeded(it) }
        val candidates = available.ifEmpty { entries }

        val maxRemaining =
            candidates.maxOfOrNull { entry ->
                entry.quota.limitValue - tracker.getUsage(entry.id)
            } ?: return candidates.first()

        val topCandidates =
            candidates.filter { entry ->
                entry.quota.limitValue - tracker.getUsage(entry.id) == maxRemaining
            }

        if (topCandidates.size == 1) return topCandidates.first()

        val totalWeight = topCandidates.sumOf { it.metadata["weight"]?.toDoubleOrNull() ?: 1.0 }
        if (totalWeight <= 0.0) return topCandidates.first()

        val pointer = Math.random() * totalWeight
        var cumulative = 0.0
        for (entry in topCandidates) {
            cumulative += entry.metadata["weight"]?.toDoubleOrNull() ?: 1.0
            if (pointer <= cumulative) return entry
        }
        return topCandidates.last()
    }

    public fun isQuotaExceeded(entry: ApiKeyEntry): Boolean = tracker.isQuotaExceeded(entry)

    public fun getAllKeys(): List<ApiKeyEntry> = entries

    public fun size(): Int = entries.size

    public fun isFallbackEnabled(): Boolean = fallbackEnabled

    public fun resetUsageCounts() {
        tracker.resetAll()
    }

    public fun getUsageCount(entryId: String): Long = tracker.getUsage(entryId)

    public fun getTracker(): QuotaTracker = tracker

    public fun getResetManager(): QuotaResetManager = resetManager

    public fun getAuditLogger(): QuotaAuditLogger = auditLogger

    public fun getUsagePercentage(entry: ApiKeyEntry): Double = tracker.getUsagePercentage(entry)

    public fun manualReset(entryId: String) {
        resetManager.manualReset(entryId)
        auditLogger.logReset(entryId, resetManager.getResetCount(entryId), true)
    }

    public fun getAuditLogs(): List<AuditLogEntry> = auditLogger.getLogs()
}

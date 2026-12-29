package com.jarvis.assistant.security.sovereign

import java.security.MessageDigest

/**
 * Tamper-evident sequential SHA-256 hash chain for `DecisionAuditTrail` & Sentry intruder logs.
 * Modifying or deleting any intermediate entry breaks `verifyChain()`.
 */
object TamperEvidentHashChain {

    const val GENESIS_HASH = "0000000000000000000000000000000000000000000000000000000000000000"

    data class ChainedEntry(
        val payload: String,
        val previousHash: String,
        val entryHash: String
    )

    fun sha256Hex(input: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(input.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun append(previousHash: String, payload: String): ChainedEntry {
        val prev = previousHash.ifBlank { GENESIS_HASH }
        val hash = sha256Hex("$prev|$payload")
        return ChainedEntry(payload = payload, previousHash = prev, entryHash = hash)
    }

    fun verifyChain(entries: List<ChainedEntry>): Boolean {
        var expectedPrev = GENESIS_HASH
        for (e in entries) {
            if (e.previousHash != expectedPrev) return false
            val recomputed = sha256Hex("${e.previousHash}|${e.payload}")
            if (recomputed != e.entryHash) return false
            expectedPrev = e.entryHash
        }
        return true
    }
}

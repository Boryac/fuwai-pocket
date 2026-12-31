package com.japt.pocket.v2.feature.qr

/**
 * One-shot credential transfer for the explicitly requested login scanner.
 * Owned by the current navigation composition, not SavedStateHandle or rememberSaveable.
 * Only the intended back-stack entry may consume its value.
 */
internal class QiekjLoginScanMailbox {
    private var targetId: String? = null
    private var pending: String? = null

    fun offer(entryId: String, value: String) {
        targetId = entryId
        pending = value
    }

    fun take(entryId: String): String? {
        if (entryId != targetId) return null
        val value = pending
        clear()
        return value
    }

    fun discardUnlessTarget(entryId: String?) {
        if (entryId != targetId) clear()
    }

    fun clear() {
        targetId = null
        pending = null
    }
}

/** A misplaced login QR cannot put the credential into generic persisted scan results. */
internal fun nonSecretQrResult(raw: String): String =
    if (raw.trim().startsWith("qiekj-login:", ignoreCase = true)) "qiekj-login:" else raw

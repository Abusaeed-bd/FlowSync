package com.flowsync.app.forward

sealed interface SendResult {
    data object Ok : SendResult
    /** Temporary problem (no internet, server busy): try again later. */
    data class Retry(val reason: String) : SendResult
    /** Permanent problem (wrong token, bad URL, missing permission): don't retry. */
    data class Fail(val reason: String) : SendResult
    /** Telegram moved the group to a new (supergroup) chat ID. */
    data class Migrated(val newChatId: String) : SendResult
}

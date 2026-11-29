package com.flame26.vaultzero.core.error

object ErrorSanitizer {
    fun sanitize(
        error: Throwable?,
        fallback: String = "An unexpected error occurred"
    ): String {
        if (error == null) return fallback
        return sanitize(error.message ?: error.toString(), fallback)
    }

    fun sanitize(
        message: String?,
        fallback: String = "An unexpected error occurred"
    ): String {
        if (message.isNullOrBlank()) return fallback

        var msg = message.trim()

        // Strip Java/Kotlin/Dart exception prefixes
        msg = msg.replace(Regex("^(java\\.lang\\.|kotlin\\.)?[A-Za-z0-9_]+Exception:\\s*"), "")
            .replace(Regex("^(Exception|FormatException|Bad state|ArgumentError|StateError|IllegalArgumentException|IllegalStateException):\\s*"), "")
            .replace("Exception: ", "")
            .replace("FormatException: ", "")

        // Strip absolute file paths (e.g. /data/user/0/..., /home/..., file:///...)
        msg = msg.replace(Regex("(?:file://)?/(?:[a-zA-Z0-9_.\\-]+/)+[a-zA-Z0-9_.\\-]+"), "[path]")

        // Strip SQLite internal code details (e.g. (code 19 SQLITE_CONSTRAINT_UNIQUE))
        msg = msg.replace(Regex("\\(code \\d+ [A-Z_]+\\)"), "")

        // Strip redundant whitespace
        msg = msg.replace(Regex("\\s+"), " ").trim()

        // Bound length for UI safety and calm UX
        if (msg.length > 200) {
            msg = msg.substring(0, 197) + "..."
        }

        return if (msg.isEmpty()) fallback else msg
    }
}

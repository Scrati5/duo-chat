package com.scrat.partnersincrime.data

/**
 * Username + password login on top of Firebase email/password auth: each username maps to a private
 * placeholder address that never receives mail. Firebase keeps usernames unique because emails are unique.
 */
object Usernames {
    private const val DOMAIN = "players.partnersincrime.app"

    fun clean(u: String) = u.trim().lowercase()
    fun toEmail(u: String) = "${clean(u)}@$DOMAIN"

    fun problem(u: String): String? = when {
        u.length < 3 -> "Username needs at least 3 characters."
        u.length > 20 -> "Username can be at most 20 characters."
        !u.matches(Regex("[a-z0-9_.]+")) -> "Use only letters, numbers, dots and underscores."
        else -> null
    }

    fun explain(e: Exception): String {
        val m = e.message ?: return e.toString()
        return when {
            m.contains("already in use", true) -> "That username is taken."
            m.contains("password is invalid", true) || m.contains("INVALID_LOGIN_CREDENTIALS") ||
                m.contains("credential is incorrect", true) || m.contains("no user record", true) -> "Wrong username or password."
            m.contains("at least 6", true) || m.contains("WEAK_PASSWORD") -> "Password needs at least 6 characters."
            m.contains("CONFIGURATION_NOT_FOUND") || m.contains("OPERATION_NOT_ALLOWED") || m.contains("sign-in provider is disabled", true) ->
                "Email/Password sign-in is turned off in Firebase Authentication > Sign-in method."
            m.contains("network", true) -> "No connection. Check your internet."
            else -> m
        }
    }
}

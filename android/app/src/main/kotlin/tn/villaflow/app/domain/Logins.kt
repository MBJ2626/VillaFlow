package tn.villaflow.app.domain

/**
 * Supabase Auth identifies accounts by email, VillaFlow by a short login. `karim` is the account
 * `karim@villaflow.test`: `.test` is reserved, so nothing can ever be sent to a stranger.
 */
private const val LOGIN_DOMAIN = "@villaflow.test"

private val accountEmail = Regex("""[a-z0-9][a-z0-9._-]*@[a-z0-9.-]+\.[a-z]+""")

/** The account of a typed login, or of a full address. Null when it cannot be one. */
fun accountEmail(typedLogin: String): String? {
    val login = typedLogin.trim().lowercase()
    return (if ('@' in login) login else login + LOGIN_DOMAIN).takeIf(accountEmail::matches)
}

/** What to show for an account. */
fun loginOf(email: String): String = email.removeSuffix(LOGIN_DOMAIN)

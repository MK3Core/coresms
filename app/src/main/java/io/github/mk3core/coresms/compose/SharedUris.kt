package io.github.mk3core.coresms.compose

/**
 * Which files shared into CoreSMS by another app may be attached.
 *
 * The compose screen is open to every app, and CoreSMS can read things those
 * apps can't: every SMS/MMS (as the default SMS app), contacts, and its own
 * private files. Without this check an app with no permissions could share
 * "content://mms/part/42" (a photo from someone else's conversation) or one
 * of CoreSMS's own files, already addressed to a number of its choosing, and
 * a single tap on Send would mail it out. So only content:// links to other
 * apps' files are taken: a real share always looks like that.
 */
object SharedUris {

    /** Providers CoreSMS can read with its own permissions, which the sharing app may not have. */
    private val PRIVILEGED_AUTHORITIES = setOf(
        "sms", "mms", "mms-sms", "telephony", "icc",
        "com.android.contacts", "contacts", "call_log",
    )

    /** True if a shared link with this [scheme] and [authority] may be attached. */
    fun allowed(scheme: String?, authority: String?, ownPackage: String): Boolean {
        if (!scheme.equals("content", ignoreCase = true)) return false
        // Authorities can list several, separated by ";".
        val authorities = authority?.lowercase()?.split(';')?.filter { it.isNotBlank() }.orEmpty()
        if (authorities.isEmpty()) return false
        val own = ownPackage.lowercase()
        return authorities.none { it in PRIVILEGED_AUTHORITIES || it == own || it.startsWith("$own.") }
    }

    /** Most an MMS can carry; the photo picker uses the same limit. */
    const val MAX_ATTACHMENTS = 10
}

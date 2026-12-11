package org.calmaphone.app.core.policy

/**
 * Anti-vishing policy that blocks launching sensitive apps (such as online banking or
 * caregiver-selected apps) while an active phone call is in progress.
 *
 * Phone impersonation scams routinely instruct seniors to keep the call open while opening
 * their banking app to authorize transfers. Requiring the senior to hang up first breaks the
 * real-time social engineering loop.
 */
object CallGuardPolicy {

    private val KNOWN_FINANCIAL_PREFIXES = listOf(
        "es.lacaixa.",
        "com.caixabank.",
        "es.caixabank.",
        "com.bbva.",
        "es.bancosantander.",
        "com.santander.",
        "com.ing.",
        "es.sabadell.",
        "com.bankinter.",
        "es.openbank.",
        "es.ibercaja.",
        "es.unicajabanco.",
        "es.abanca.",
        "com.kutxabank.",
        "es.cajamar.",
        "es.imaginbank.",
        "com.revolut.",
        "de.number26.",
        "com.paypal.",
        "com.bizum."
    )

    fun isKnownFinancialPackage(packageName: String): Boolean {
        val normalized = packageName.trim().lowercase()
        if (normalized.isEmpty()) return false
        return KNOWN_FINANCIAL_PREFIXES.any { normalized.startsWith(it) }
    }

    fun isAppBlockedDuringCall(
        packageName: String,
        isCallActive: Boolean,
        antiScamEnabled: Boolean,
        guardedPackages: Set<String>
    ): Boolean {
        if (!isCallActive) return false
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return false
        if (pkg in guardedPackages) return true
        return antiScamEnabled && isKnownFinancialPackage(pkg)
    }
}

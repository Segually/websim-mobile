package dev.segually.websim.data

/** What the Developer page shows about the signed-in account: access flags, and anything about it that wouldn't normally happen. */
class DevAccountInfo(
    /** The site's Worlds access (`GET /worlds/access`); null when the answer was an error. */
    val worldsAccess: Boolean?,
    val staff: Boolean,
    /** Roles of the user in worlds they belong to, "curator" or "admin" being the moderating ones. */
    val worldRoles: List<String>,
    val gifted: ApiSubscription?,
    val test: ApiSubscription?,
    val plan: String?,
    val anomalies: List<String>,
) {
    val moderator: String get() {
        val admin = worldRoles.count { it == "admin" }; val curator = worldRoles.count { it == "curator" }
        val parts = buildList {
            if (staff) add("site admin")
            if (admin > 0) add("admin of $admin world${if (admin == 1) "" else "s"}")
            if (curator > 0) add("curator of $curator world${if (curator == 1) "" else "s"}")
        }
        return if (parts.isNotEmpty()) "Yes: " + parts.joinToString(", ") else if (worldsAccess == null) "Unknown" else "No"
    }
}

/**
 * Reads the account's plan, balance and access, and checks them against each other. Each check is a combination the site's own
 * rules don't produce, so a hit means the account (or what the API says about it) is in an unusual state.
 */
suspend fun loadDevAccount(api: WebsimApi, staff: Boolean): DevAccountInfo {
    val usage = runCatching { api.usage() }.getOrNull()
    val balances = runCatching { api.balances() }.getOrNull()
    val access = runCatching { api.worldsAccess() }.getOrNull()
    val roles = if (access == true) runCatching { api.worldRoles() }.getOrDefault(emptyList()) else emptyList()
    val found = mutableListOf<String>()
    if (usage == null) found += "Couldn't read the plan (GET /user/usage failed)"
    else {
        val plan = usage.plan
        val sub = usage.subscription; val gift = usage.giftSubscription; val test = usage.testSubscription
        val paid = plan != null && !plan.equals("free", true)
        if (paid && sub == null && gift == null && test == null) found += "Plan is \"$plan\" but no subscription of any kind is on record"
        if (sub != null && gift != null) found += "A paid subscription and a gift subscription are both active"
        if (sub != null && gift == null && test == null && plan != null && sub.productCode != null && !plan.equals(sub.productCode, true)) found += "Usage says plan \"$plan\" but the subscription is \"${sub.productCode}\""
        if (usage.usage?.hasPremiumModelAccess == true && !paid && gift == null && test == null) found += "Premium models are unlocked on the free plan"
        val end = sub?.currentPeriodEnd
        if (end != null && !sub.cancelAtPeriodEnd && end < kotlin.time.Clock.System.now().epochSeconds - 86_400) found += "The subscription's renewal date (${usDate(end)}) is in the past and it isn't set to cancel"
    }
    if (balances != null && (balances.credit < 0 || balances.subscriptionCredit < 0)) found += "Negative credit balance (${balances.credit} + ${balances.subscriptionCredit} subscription)"
    return DevAccountInfo(access, staff, roles, usage?.giftSubscription, usage?.testSubscription, usage?.plan, found)
}

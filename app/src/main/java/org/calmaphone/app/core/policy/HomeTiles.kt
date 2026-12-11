package org.calmaphone.app.core.policy

/**
 * Which tiles the Home grid shows, and which ones move to the app drawer when they do not fit.
 *
 * Pure arithmetic, shared by the two screens that must agree on it: the grid renders what fits, and
 * the drawer lists the rest. Deriving it in one place is the point -- when the grid and the drawer
 * computed capacity separately, the grid ignored the limit and laid surplus rows out past the
 * bottom of the screen, taking the Phone tile with them (C-07).
 */
object HomeTiles {

    /** Stable identifiers for the built-in tiles, in the order they claim grid slots. */
    const val PHONE = "phone"
    const val CALMA_WA = "whatsapp"
    const val SMS = "messages"
    const val CAMERA = "camera"
    const val GALLERY = "gallery"
    const val CONTACTS = "contacts"
    const val IDENTITY = "identity"
    const val MAP = "map"
    const val APPS_DRAWER = "apps_drawer"
    const val SOS = "sos"

    /** Prefix for a favourite external app's tile key: "app_" plus its package name. */
    const val APP_PREFIX = "app_"

    /**
     * Prefix for the external dialer that stands in for Phone when the built-in one is disabled.
     * It IS the phone tile in that configuration, so it is pinned like Phone itself.
     */
    const val DIALER_PREFIX = "dialer_"

    fun appKey(packageName: String): String = APP_PREFIX + packageName
    fun packageOf(key: String): String? =
        if (key.startsWith(APP_PREFIX)) key.removePrefix(APP_PREFIX) else null

    /**
     * Tiles that must never be pushed off the grid, whatever else is enabled.
     *
     * Phone because a senior who cannot call anyone has an unusable phone; SOS because it is the
     * emergency affordance; the drawer tile because it is where everything else went, so dropping
     * it would strand the overflow with no way to reach it.
     */
    private val PINNED_KEYS = setOf(PHONE, SOS, APPS_DRAWER)

    /** Whether a tile key must never be pushed off the grid. */
    fun isPinned(key: String): Boolean = key in PINNED_KEYS || key.startsWith(DIALER_PREFIX)

    /**
     * The full ordered list of tiles the caregiver has enabled, most important first.
     *
     * The drawer tile is deliberately absent here: whether it appears is decided by [split], since
     * it is only meaningful when something actually overflowed or the caregiver enabled it.
     */
    fun orderedKeys(flags: Flags, favouritePackages: List<String>): List<String> = buildList {
        if (flags.phone) add(PHONE)
        if (flags.calmaWa) add(CALMA_WA)
        if (flags.sms) add(SMS)
        if (flags.camera) add(CAMERA)
        if (flags.gallery) add(GALLERY)
        if (flags.contacts) add(CONTACTS)
        if (flags.identity) add(IDENTITY)
        if (flags.map) add(MAP)
        favouritePackages.distinct().forEach { add(appKey(it)) }
        if (flags.sos) add(SOS)
    }

    /**
     * Splits [ordered] into the tiles the grid shows and the ones the drawer receives.
     *
     * @param columns grid columns; capacity is [HomeLayout.MAX_ROWS] rows of that width.
     * @param drawerEnabled the caregiver turned the external-apps drawer on. The drawer tile is
     *   also forced in whenever something overflows, because otherwise the overflow is unreachable.
     *
     * Overflow order follows [ordered], so the least important tiles are the ones that move. The
     * drawer sorts what it receives alphabetically; that is presentation, not policy, and belongs
     * to the drawer.
     */
    fun split(ordered: List<String>, columns: Int, drawerEnabled: Boolean): TileSplit {
        val capacity = HomeLayout.totalSlots(columns)

        // Does everything fit with the drawer tile added only if the caregiver asked for it?
        val withDrawerIfEnabled = if (drawerEnabled) ordered + APPS_DRAWER else ordered
        if (withDrawerIfEnabled.size <= capacity) {
            return TileSplit(onGrid = withDrawerIfEnabled, inDrawer = emptyList())
        }

        // It does not fit, so the drawer tile is mandatory: it is the destination for the rest.
        val pinned = ordered.filter { isPinned(it) }
        val rest = ordered.filterNot { isPinned(it) }
        val room = (capacity - pinned.size - 1).coerceAtLeast(0) // -1 for the drawer tile itself

        val kept = rest.take(room)
        val overflow = rest.drop(room)

        // Rebuild in the original order so the grid's own arrangement is preserved, then append the
        // drawer tile, which sits next to SOS at the end.
        val keptSet = kept.toSet()
        val onGrid = ordered.filter { isPinned(it) || it in keptSet } + APPS_DRAWER

        return TileSplit(onGrid = onGrid, inDrawer = overflow)
    }

    /**
     * How many favourite apps can actually claim a grid slot.
     *
     * The caregiver's app screen used to ask [HomeLayout.maxFavorites], which assumes the grid
     * holds three fixed tiles -- Phone, Messages, Camera. The grid grew to eight built-ins plus
     * the drawer and SOS, so the advertised quota was a number nothing honoured: with three
     * columns it offered five favourite slots while [split] had three to give, and the two extra
     * apps the caregiver starred landed in the drawer with no explanation. The quota is derived
     * from the same ordered list [split] works on, so the two cannot disagree again.
     */
    fun favouriteCapacity(flags: Flags, columns: Int, drawerEnabled: Boolean): Int {
        val builtins = orderedKeys(flags, emptyList()).size
        val drawerSlot = if (drawerEnabled) 1 else 0
        return (HomeLayout.totalSlots(columns) - builtins - drawerSlot).coerceAtLeast(0)
    }

    /** Feature-catalog identifiers behind each built-in tile. */
    object FeatureIds {
        const val PHONE = "feature_custom_phone"
        const val CALMA_WA = "feature_calma_wa"
        const val SMS = "feature_custom_sms"
        const val CAMERA = "feature_custom_camera"
        const val GALLERY = "feature_custom_gallery"
        const val CONTACTS = "feature_custom_contacts"
        const val IDENTITY = "feature_user_identity"
        const val MAP = "feature_calma_map"
    }

    /** Which built-in tiles are enabled. */
    data class Flags(
        val phone: Boolean,
        val calmaWa: Boolean,
        val sms: Boolean,
        val camera: Boolean,
        val gallery: Boolean,
        val contacts: Boolean,
        val identity: Boolean,
        val map: Boolean,
        val sos: Boolean
    )
}

data class TileSplit(
    /** Tile keys the Home grid renders, in grid order. */
    val onGrid: List<String>,
    /** Tile keys that did not fit and are reachable through the app drawer. */
    val inDrawer: List<String>
) {
    val hasOverflow: Boolean get() = inDrawer.isNotEmpty()
}

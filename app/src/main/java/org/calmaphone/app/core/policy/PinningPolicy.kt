package org.calmaphone.app.core.policy

/**
 * Whether screen pinning can be used at all, given what the caregiver has enabled.
 *
 * K-01: without Device Owner, containment is Android's own screen pinning, and Android drops it
 * the moment another app takes the foreground. Every departure therefore has to pause lock task
 * (see `KioskGate`) and re-arm it on return -- and re-arming raises the system's "pin this
 * screen?" confirmation dialog, on the senior's Home screen, every single time.
 *
 * The product decision is that this is not acceptable: **if the senior can open another app,
 * pinning is not offered.** A caregiver who wants pinning turns those features off first.
 *
 * Only the external-apps drawer used to be treated as incompatible. That missed the two features
 * whose entire purpose is to hand the senior to another app -- Calma WA opens WhatsApp for chats,
 * calls and voice notes, and Calma Mapa opens Google Maps -- plus Calma ID's "see my home on the
 * map" button. With any of those on, pinning was silently useless: lost on the first tap, and
 * only ever re-armed if a caregiver happened to open the admin console.
 */
object PinningPolicy {

    /** A feature that hands the senior to another app, so it cannot coexist with pinning. */
    enum class Conflict {
        /** The app drawer and Home favourites launch installed apps directly. */
        EXTERNAL_APPS,

        /** Calma WA opens WhatsApp for every one of its actions. */
        CALMA_WA,

        /** Calma Mapa opens a maps app for both of its buttons. */
        CALMA_MAP,

        /** Calma ID offers "see my home on the map", which leaves for a maps app. */
        USER_IDENTITY
    }

    /**
     * What currently stands between this device and screen pinning. Empty means pinning is
     * available.
     */
    fun conflicts(
        externalAppsEnabled: Boolean,
        calmaWaEnabled: Boolean,
        calmaMapEnabled: Boolean,
        userIdentityEnabled: Boolean
    ): Set<Conflict> = buildSet {
        if (externalAppsEnabled) add(Conflict.EXTERNAL_APPS)
        if (calmaWaEnabled) add(Conflict.CALMA_WA)
        if (calmaMapEnabled) add(Conflict.CALMA_MAP)
        if (userIdentityEnabled) add(Conflict.USER_IDENTITY)
    }

}

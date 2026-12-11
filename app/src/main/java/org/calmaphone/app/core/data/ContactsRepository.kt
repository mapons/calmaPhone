package org.calmaphone.app.core.data

import android.os.SystemClock
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import org.calmaphone.app.core.telephony.PhoneNumberMatcher
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

open class ContactsRepository(private val context: Context) {

    // In-memory contacts cache. ContactsContract queries are expensive (IPC + cursor) and
    // occurred repeatedly. Internal writes invalidate cache; external changes are picked up on TTL expiry.
    @Volatile
    private var cachedContacts: List<ContactModel>? = null
    @Volatile
    private var cachedIndex: Map<String, List<ContactModel>> = emptyMap()
    @Volatile
    private var cacheCreatedTimestamp = 0L

    fun invalidateCache() {
        // C-04: the index must go with the list. Leaving it populated served renamed or deleted
        // contacts from a cache that had supposedly been invalidated.
        cachedContacts = null
        cachedIndex = emptyMap()
    }

    /** Serialises refreshes so concurrent callers share one provider read. */
    private val refreshLock = Any()

    @Volatile
    private var changeObserver: android.database.ContentObserver? = null

    /**
     * Invalidates the cache when the address book actually changes.
     *
     * Without this the only freshness mechanism was a thirty-second TTL, which is the worst of
     * both: a contact edited in another app stayed wrong for half a minute, AND the phone screen
     * re-read the whole provider on essentially every open, because a senior does not open it
     * twice within thirty seconds. The provider says when something changed, so the cache can be
     * long-lived and still correct -- and the list is on screen the moment the screen is.
     */
    fun startObservingChanges() {
        if (changeObserver != null) return
        val observer = object : android.database.ContentObserver(
            android.os.Handler(android.os.Looper.getMainLooper())
        ) {
            override fun onChange(selfChange: Boolean) = invalidateCache()
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI,
                true,
                observer
            )
        }.onSuccess {
            changeObserver = observer
        }.onFailure {
            Log.w(TAG, "Could not observe contact changes; falling back to the cache TTL", it)
        }
    }

    /**
     * The address book already in memory, or null when nothing usable is cached.
     *
     * Never touches the provider and never blocks, so a screen can render its list on the first
     * frame instead of showing an empty one until an IO hop comes back.
     */
    open fun cachedContactsOrNull(): List<ContactModel>? = freshCache()

    /** Single background thread for refreshes requested from system callbacks. */
    private val refreshExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "contacts-refresh").apply { isDaemon = true }
    }

    /**
     * Warms the cache off the calling thread, for callers that run on a system callback and must
     * not query the provider inline (the call filter). The result lands in the cache for the next
     * lookup; a caller that needs the answer now uses [getContacts] from a background thread.
     */
    open fun refreshAsync() {
        if (freshCache() != null) return
        try {
            refreshExecutor.execute {
                try {
                    getContacts()
                } catch (e: Exception) {
                    Log.w(TAG, "Background contacts refresh failed", e)
                }
            }
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            Log.w(TAG, "Background contacts refresh rejected", e)
        }
    }

    /** The cached list while it is still fresh. */
    private fun freshCache(): List<ContactModel>? {
        val cached = cachedContacts ?: return null
        // U-17: elapsedRealtime, not wall clock. A backwards clock adjustment -- NTP sync, a
        // timezone fix, the user changing the date -- made the elapsed time negative, so the cache
        // compared as fresh forever and stopped ever refreshing.
        return if (SystemClock.elapsedRealtime() - cacheCreatedTimestamp < CACHE_TTL_MS) cached else null
    }

    @Volatile
    private var lastReadFailed = false

    open fun hasReadContactsPermission(): Boolean {
        return androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CONTACTS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    /**
     * Initial contact loading state available synchronously at composition time without IO.
     */
    open fun initialContactsLoadResult(): ContactsLoadResult {
        if (!hasReadContactsPermission()) {
            return ContactsLoadResult.Error(isPermissionMissing = true)
        }
        val cached = freshCache() ?: return ContactsLoadResult.Loading
        return if (cached.isEmpty()) ContactsLoadResult.Empty else ContactsLoadResult.Data(cached)
    }

    /**
     * Single shared contact loader (AR-02, S-14, T-201).
     * Replaces copy-pasted catchSuspendNonCancellation query blocks across senior screens.
     */
    @Suppress("TooGenericExceptionCaught")
    open suspend fun loadContacts(forceRefresh: Boolean = false): ContactsLoadResult =
        withContext(Dispatchers.IO) {
            if (!hasReadContactsPermission()) {
                return@withContext ContactsLoadResult.Error(isPermissionMissing = true)
            }
            if (!forceRefresh) {
                val cached = freshCache()
                if (cached != null) {
                    return@withContext if (cached.isEmpty()) ContactsLoadResult.Empty else ContactsLoadResult.Data(cached)
                }
            }
            try {
                val queried = queryContacts()
                if (queried == null) {
                    val permMissing = !hasReadContactsPermission()
                    return@withContext ContactsLoadResult.Error(isPermissionMissing = permMissing)
                }
                synchronized(refreshLock) {
                    cachedContacts = queried
                    cachedIndex = queried
                        .filter { indexKeyOf(it.phoneNumber) != null }
                        .groupBy { indexKeyOf(it.phoneNumber)!! }
                    cacheCreatedTimestamp = SystemClock.elapsedRealtime()
                }
                if (queried.isEmpty()) ContactsLoadResult.Empty else ContactsLoadResult.Data(queried)
            } catch (expectedSecurityException: SecurityException) {
                Log.e(TAG, "Contacts permission denied during query", expectedSecurityException)
                ContactsLoadResult.Error(isPermissionMissing = true)
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (expectedException: Exception) {
                Log.e(TAG, "Unexpected error reading contacts", expectedException)
                ContactsLoadResult.Error(isPermissionMissing = false)
            }
        }

    /**
     * Flow of [ContactsLoadResult] emitting initial state immediately then updating with provider query.
     */
    open fun loadContactsFlow(forceRefresh: Boolean = false): Flow<ContactsLoadResult> =
        flow {
            val initial = initialContactsLoadResult()
            emit(initial)
            if (initial is ContactsLoadResult.Loading || forceRefresh) {
                emit(loadContacts(forceRefresh))
            }
        }.flowOn(Dispatchers.IO)

    /**
     * Whether the address book could actually be read.
     *
     * False after a failed provider read -- typically READ_CONTACTS revoked or not yet granted.
     * The call filter consults this so it can fail OPEN: a phone that cannot read its contacts must
     * let calls through, never silently reject all of them (U-05).
     */
    open fun areContactsAvailable(): Boolean {
        getContacts()
        return !lastReadFailed
    }


    /**
     * The address book, from cache when it is fresh and from the provider otherwise.
     *
     * Refreshes are serialised. Opening the phone screen fans out into several concurrent readers
     * -- the contact list, the call log and the missed-call count all call this -- and each one
     * used to run its own full provider query on a cold cache, so the screen paid for the same
     * read three times over.
     */
    fun getContacts(): List<ContactModel> {
        freshCache()?.let { return it }
        synchronized(refreshLock) {
            // A caller that held the lock ahead of us may have just refreshed it.
            freshCache()?.let { return it }
            return refreshLocked()
        }
    }

    private fun refreshLocked(): List<ContactModel> {
        val queried = queryContacts()
        if (queried == null) {
            // Do not cache a failure: retry on the next call rather than pinning "no contacts"
            // for the whole TTL. Serve the previous good list if we still have one.
            return cachedContacts ?: emptyList()
        }
        return queried.also { list ->
            cachedContacts = list
            // Index by trailing digits: converts number lookups into direct O(1) map access.
            // C-04: groupBy, not associateBy. associateBy silently keeps the LAST entry for a
            // duplicate key, and the query sorts STARRED DESC, so for the same person present twice
            // -- Google sync plus a SIM import, two raw contacts that never aggregated -- the
            // starred copy was emitted first and therefore overwritten by the unstarred one. Under
            // FAVORITES_ONLY that silently rejected calls from a favourite.
            cachedIndex = list
                .filter { indexKeyOf(it.phoneNumber) != null }
                .groupBy { indexKeyOf(it.phoneNumber)!! }
            cacheCreatedTimestamp = SystemClock.elapsedRealtime()
        }
    }

    /** Returns null when the provider could not be read at all -- distinct from an empty book. */
    private fun queryContacts(): List<ContactModel>? {
        val contactsList = mutableListOf<ContactModel>()
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
            ContactsContract.CommonDataKinds.Phone.STARRED
        )
        val sortOrder = "${ContactsContract.CommonDataKinds.Phone.STARRED} DESC, ${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"

        try {
            val cursor = context.contentResolver.query(uri, projection, null, null, sortOrder)
            cursor?.use {
                val idIndex = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIndex = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val photoIndex = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                val starredIndex = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.STARRED)

                while (it.moveToNext()) {
                    val id = it.getString(idIndex) ?: ""
                    val rawName = it.getString(nameIndex)
                    val name = if (rawName.isNullOrBlank()) defaultContactName() else rawName
                    val number = it.getString(numberIndex) ?: ""
                    val photoStr = it.getString(photoIndex)
                    val photoUri = photoStr?.let { uriStr -> Uri.parse(uriStr) }
                    val isStarred = it.getInt(starredIndex) == 1

                    contactsList.add(
                        ContactModel(
                            id = id,
                            name = name,
                            phoneNumber = number,
                            photoUri = photoUri,
                            isStarred = isStarred
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // U-05: a failed read is NOT an empty address book. Returning an empty list here made
            // the two indistinguishable, and CONTACTS_ONLY / FAVORITES_ONLY then rejected every
            // incoming call -- invisibly, since the screening response sets skipNotification.
            Log.e(TAG, "Error reading contacts", e)
            lastReadFailed = true
            return null
        }

        lastReadFailed = false
        // Phone.CONTENT_URI returns one row per number. Deduplicate (contactId, number) pairs
        // to prevent Compose lazy list key duplication crashes.
        return contactsList.distinctBy { "${it.id}|${normalizeDigits(it.phoneNumber)}" }
    }

    /** Normalized number containing only trailing digits for fast matching. */
    private fun normalizeDigits(number: String): String = PhoneNumberMatcher.normalize(number)

    /**
     * Bucket key for the fast lookup index, or null when the number must not be indexed.
     *
     * The last nine digits are deliberately kept as the key: they tolerate a stored "+34" that an
     * incoming number lacks, which is the common case. What they cannot do is identify a contact on
     * their own -- an international number ending in the same nine digits collides -- so a hit is
     * only ever a candidate, confirmed by PhoneNumberUtils.compare (C-04).
     *
     * Rejects anything under seven digits, which keeps short codes, and rows whose number contains
     * no digits at all, out of the index. A digit-free number used to be indexed under the empty
     * string, where any non-numeric SMS sender landed on it.
     */
    private fun indexKeyOf(number: String): String? = PhoneNumberMatcher.indexKey(number)

    private fun defaultContactName(): String {
        return try {
            context.getString(org.calmaphone.app.R.string.unknown_contact)
        } catch (e: Exception) {
            "Unknown"
        }
    }

    fun addContact(
        name: String,
        phoneNumber: String,
        isStarred: Boolean = false,
        photoBytes: ByteArray? = null
    ): Boolean {
        if (phoneNumber.isBlank()) return false
        val cleanName = name.ifBlank { defaultContactName() }
        return try {
            val ops = ArrayList<ContentProviderOperation>()

            val rawContactInsertIndex = ops.size
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                    .withValue(ContactsContract.RawContacts.STARRED, if (isStarred) 1 else 0)
                    .build()
            )

            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactInsertIndex)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                    .build()
            )

            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactInsertIndex)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phoneNumber)
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                    .build()
            )

            if (photoBytes != null && photoBytes.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactInsertIndex)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, photoBytes)
                        .build()
                )
            }

            val results = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            invalidateCache()
            Log.i(TAG, "Contact added successfully [Starred: $isStarred, Photo: ${photoBytes != null}]")
            results.isNotEmpty()
        } catch (e: Exception) {
            Log.e(TAG, "Error adding contact", e)
            false
        }
    }



    /**
     * Looks up contact by phone number using fast index lookup with PhoneNumberUtils.compare fallback
     * (tolerating country codes like +34, whitespace, hyphens, and formatting).
     */
    /**
     * Cache-only lookup: never queries the provider, so it is safe on a system callback.
     *
     * Returns null both when the number is unknown AND when the cache is cold, which the caller
     * must treat as "not resolved yet" rather than "not a contact" (C-03). The filter deliberately
     * does NOT use this: deciding reject-vs-allow on a cold cache would hang up on a family member.
     */
    open fun getCachedContactByNumber(rawNumber: String): ContactModel? {
        if (rawNumber.isBlank()) return null
        val index = cachedIndex
        if (index.isEmpty()) return null
        val bucket = indexKeyOf(rawNumber)?.let { index[it] }.orEmpty()
        val confirmed = bucket.filter { candidate ->
            @Suppress("DEPRECATION")
            PhoneNumberUtils.compare(context, rawNumber, candidate.phoneNumber)
        }
        return confirmed.firstOrNull { it.isStarred } ?: confirmed.firstOrNull()
    }

    open fun getContactByNumber(rawNumber: String): ContactModel? {
        if (rawNumber.isBlank()) return null
        val contacts = getContacts() // ensures index is populated

        // C-04: the index gives candidates, never an answer. Every hit is confirmed by
        // PhoneNumberUtils.compare before it is returned -- previously the first entry to survive
        // associateBy was returned unverified, which made the documented "robust fallback" below
        // unreachable exactly when it was needed.
        val bucket = indexKeyOf(rawNumber)?.let { cachedIndex[it] }.orEmpty()
        val confirmed = bucket.filter { candidate ->
            @Suppress("DEPRECATION")
            PhoneNumberUtils.compare(context, rawNumber, candidate.phoneNumber)
        }
        if (confirmed.isNotEmpty()) {
            // When the same person is in the book twice, the starred copy is the one that matters:
            // it is what FAVORITES_ONLY consults before deciding whether to let the call through.
            return confirmed.firstOrNull { it.isStarred } ?: confirmed.first()
        }

        // Robust fallback using Android's PhoneNumberUtils.compare
        return contacts.firstOrNull { contact ->
            @Suppress("DEPRECATION")
            PhoneNumberUtils.compare(context, rawNumber, contact.phoneNumber)
        }
    }

    fun getContactNameByNumber(rawNumber: String): String {
        return getContactByNumber(rawNumber)?.name ?: rawNumber
    }

    fun getContactByName(nameQuery: String): ContactModel? {
        if (nameQuery.isBlank()) return null
        val contacts = getContacts()
        return contacts.firstOrNull {
            it.name.contains(nameQuery, ignoreCase = true)
        }
    }

    companion object {
        /** Below this, an index key is a short code or noise rather than a phone number. */
        private const val MIN_INDEXABLE_DIGITS = 7

        private const val TAG = "ContactsRepository"
        /**
         * How long the cached address book is trusted without re-reading the provider.
         *
         * Long on purpose: [startObservingChanges] invalidates on the provider's own change
         * notification, so this is the backstop for the case where the observer could not be
         * registered, not the mechanism that keeps contacts current.
         */
        private const val CACHE_TTL_MS = 10 * 60_000L
    }
}

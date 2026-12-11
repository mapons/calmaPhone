package org.calmaphone.app.features.calmawa.ui

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import org.calmaphone.app.core.designsystem.SeniorBannerStyle
import org.calmaphone.app.core.designsystem.showSeniorBanner
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import org.calmaphone.app.core.telephony.PhoneNumberMatcher
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.features.calmawa.di.CalmaWaContainer
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.R
import org.calmaphone.app.features.calmawa.audio.AudioRecorderHelper
import org.calmaphone.app.features.calmawa.call.CallAutoHangupManager
import org.calmaphone.app.features.calmawa.data.CalmaWaRepository
import org.calmaphone.app.features.calmawa.model.WhatsAppContact
import org.calmaphone.app.features.calmawa.service.CalmaWaNotificationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class CalmaWaViewModel(
    application: Application,
    private val repository: CalmaWaRepository,
    private val callAutoHangupManager: CallAutoHangupManager,
    private val pinSecurityManager: IPinSecurityManager
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = CalmaWaContainer.getInstance(application).repository,
        callAutoHangupManager = CalmaWaContainer.getInstance(application).callAutoHangupManager,
        pinSecurityManager = ((application as? AppContainerProvider)?.container
            ?: org.calmaphone.app.core.di.DefaultAppContainer(application)).pinSecurityManager
    )

    private val audioRecorderHelper: AudioRecorderHelper = AudioRecorderHelper(application)

    private val _rawContacts = MutableStateFlow<List<WhatsAppContact>>(emptyList())
    val unreadCounts: StateFlow<Map<String, Int>> = CalmaWaNotificationService.unreadCounts

    val isOnlyFavoritesEnabled: StateFlow<Boolean> = pinSecurityManager.isOnlyFavoritesEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Combines contacts with real-time unread messages count matching sender or number,
    // respects onlyFavorites setting and ensures favorites always appear first.
    val contacts: StateFlow<List<WhatsAppContact>> = combine(
        _rawContacts,
        unreadCounts,
        pinSecurityManager.isOnlyFavoritesEnabled
    ) { contactList, unreadMap, onlyFavs ->
        val mapped = contactList.map { contact ->
            val unreadCount = matchUnreadCount(contact, unreadMap)
            if (contact.unreadCount != unreadCount) {
                contact.copy(unreadCount = unreadCount)
            } else {
                contact
            }
        }
        val sorted = mapped.sortedWith(
            compareByDescending<WhatsAppContact> { it.isStarred }
                .thenBy { it.name.lowercase() }
        )
        if (onlyFavs) {
            sorted.filter { it.isStarred }
        } else {
            sorted
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Audio Recorder State
    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingDurationSeconds = MutableStateFlow(0)
    val recordingDurationSeconds: StateFlow<Int> = _recordingDurationSeconds.asStateFlow()

    private val _amplitudes = MutableStateFlow<List<Float>>(emptyList())
    val amplitudes: StateFlow<List<Float>> = _amplitudes.asStateFlow()

    private val _recordedAudioFile = MutableStateFlow<File?>(null)
    val recordedAudioFile: StateFlow<File?> = _recordedAudioFile.asStateFlow()

    private val _isConnectingCall = MutableStateFlow<String?>(null)
    val isConnectingCall: StateFlow<String?> = _isConnectingCall.asStateFlow()

    val hasActiveCall: StateFlow<Boolean> = CalmaWaNotificationService.hasActiveCall

    fun hangUpCall(): Boolean = callAutoHangupManager.attemptHangUp()

    fun clearConnectingCall() {
        _isConnectingCall.value = null
    }

    private var recordingTickerJob: Job? = null
    private var amplitudeSamplerJob: Job? = null

    init {
        loadContacts()
    }

    fun loadContacts(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                repository.getWhatsAppContacts(forceRefresh)
            }
            _rawContacts.value = list
        }
    }

    fun getContactById(contactId: String): WhatsAppContact? {
        return contacts.value.firstOrNull { it.contactId == contactId }
            ?: _rawContacts.value.firstOrNull { it.contactId == contactId }
    }

    // --- Audio Recording Controls ----------------------------------------------------------------

    fun startRecording() {
        if (_isRecording.value) return

        _recordedAudioFile.value = null
        _recordingDurationSeconds.value = 0
        _amplitudes.value = emptyList()

        val result = audioRecorderHelper.startRecording()
        if (result.isSuccess) {
            _isRecording.value = true

            // Duration timer ticker
            recordingTickerJob = viewModelScope.launch {
                var seconds = 0
                while (_isRecording.value) {
                    delay(1000)
                    seconds++
                    _recordingDurationSeconds.value = seconds
                }
            }

            // Waveform amplitude sampler (every 80ms)
            amplitudeSamplerJob = viewModelScope.launch {
                while (_isRecording.value) {
                    val amp = audioRecorderHelper.getNormalizedAmplitude()
                    val currentList = _amplitudes.value.toMutableList()
                    currentList.add(amp)
                    if (currentList.size > 60) {
                        currentList.removeAt(0)
                    }
                    _amplitudes.value = currentList
                    delay(80)
                }
            }
        } else {
            getApplication<Application>().showSeniorBanner(R.string.calmawa_record_error, style = SeniorBannerStyle.Error)
        }
    }

    fun stopRecording() {
        if (!_isRecording.value) return

        recordingTickerJob?.cancel()
        amplitudeSamplerJob?.cancel()
        _isRecording.value = false

        val elapsedTimerMs = _recordingDurationSeconds.value * 1000L
        val helperDurationMs = audioRecorderHelper.getRecordingDurationMs()
        val file = audioRecorderHelper.stopRecording()
        val finalDurationMs = maxOf(elapsedTimerMs, helperDurationMs, audioRecorderHelper.getRecordingDurationMs())

        if (file != null && finalDurationMs >= 500) {
            _recordedAudioFile.value = file
            // Coerce valid short recordings (< 1s) to 1s so the UI displays 00:01 rather than 00:00
            if (_recordingDurationSeconds.value == 0) {
                _recordingDurationSeconds.value = 1
            }
        } else {
            audioRecorderHelper.cancelRecording()
            _recordedAudioFile.value = null
            _recordingDurationSeconds.value = 0
            getApplication<Application>().showSeniorBanner(R.string.calma_wa_audio_too_short, style = SeniorBannerStyle.Warning)
        }
    }

    fun cancelRecording() {
        recordingTickerJob?.cancel()
        amplitudeSamplerJob?.cancel()
        _isRecording.value = false
        _recordingDurationSeconds.value = 0
        _amplitudes.value = emptyList()
        _recordedAudioFile.value = null
        audioRecorderHelper.cancelRecording()
    }

    fun sendRecordedAudio(context: Context, contact: WhatsAppContact) {
        val file = _recordedAudioFile.value
        if (file == null || !file.exists()) {
            context.showSeniorBanner(R.string.calma_wa_audio_not_found, style = SeniorBannerStyle.Error)
            return
        }

        if (!AudioRecorderHelper.isWhatsAppInstalled(context)) {
            context.showSeniorBanner(R.string.calma_wa_not_installed, style = SeniorBannerStyle.Warning)
            clearRecording()
            return
        }

        try {
            val phone = contact.phoneE164.ifBlank { contact.phoneNumber.filter { it.isDigit() } }
            context.startActivity(AudioRecorderHelper.createShareIntent(context, file, phone))
        } catch (e: ActivityNotFoundException) {
            Log.e(TAG, "WhatsApp activity not found when sharing audio, attempting fallback chooser", e)
            shareThroughChooser(context, file, R.string.calma_wa_not_installed)
        } catch (e: Exception) {
            Log.e(TAG, "Error sharing audio to WhatsApp, attempting fallback chooser", e)
            shareThroughChooser(context, file, R.string.calmawa_share_error)
        } finally {
            // F-09: one reset, in a finally.
            //
            // This block was written out four times -- once per exit path -- and they had already
            // begun to differ, which on this screen means a recording that cannot be re-recorded
            // because the UI still believes one is in progress. The `finally` also covers the path
            // nobody wrote a copy for: an exception thrown from the fallback chooser itself.
            clearRecording()
        }
    }

    /**
     * Hands the file to whatever else on the phone can send it.
     *
     * The file is deliberately NOT deleted on the way out: WhatsApp reads it asynchronously after
     * the intent returns, so deleting here sends an empty message.
     */
    private fun shareThroughChooser(context: Context, file: java.io.File, failureMessage: Int) {
        try {
            val fallbackIntent = AudioRecorderHelper.createFallbackShareIntent(context, file)
            val chooser = Intent.createChooser(
                fallbackIntent,
                context.getString(R.string.calma_wa_btn_record_audio)
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(chooser)
        } catch (ex: Exception) {
            Log.e(TAG, "Fallback share also failed", ex)
            context.showSeniorBanner(failureMessage, style = SeniorBannerStyle.Error)
        }
    }

    /** Returns the recorder to rest without deleting the audio the send is still reading. */
    private fun clearRecording() {
        audioRecorderHelper.releaseAfterSend()
        _isRecording.value = false
        _recordingDurationSeconds.value = 0
        _amplitudes.value = emptyList()
        _recordedAudioFile.value = null
    }

    // --- Communication Deeplinks -----------------------------------------------------------------

    fun openChat(context: Context, contact: WhatsAppContact) {
        openChatWithNumber(context, contact.phoneE164.ifBlank { contact.phoneNumber })
    }

    /**
     * Opens a WhatsApp conversation with [rawNumber].
     *
     * Reachable by number so the Contacts app can share this one implementation instead of
     * rebuilding the wa.me intent itself (F-01). Resolving the package covers WhatsApp Business,
     * which a hardcoded "com.whatsapp" does not.
     */
    fun openChatWithNumber(context: Context, rawNumber: String) {
        val targetPkg = AudioRecorderHelper.getInstalledWhatsAppPackage(context)
        if (targetPkg == null) {
            context.showSeniorBanner(R.string.calma_wa_not_installed, style = SeniorBannerStyle.Warning)
            return
        }
        try {
            val phone = rawNumber.filter { it.isDigit() }
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$phone")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(targetPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error opening WhatsApp chat", e)
            context.showSeniorBanner(R.string.calma_wa_not_installed, style = SeniorBannerStyle.Warning)
        }
    }

    fun launchAudioCall(context: Context, contact: WhatsAppContact) {
        val targetPkg = AudioRecorderHelper.getInstalledWhatsAppPackage(context)
        if (targetPkg == null) {
            context.showSeniorBanner(R.string.calma_wa_not_installed, style = SeniorBannerStyle.Warning)
            return
        }

        val rowId = contact.getVoipCallDataRowId(targetPkg)
        if (rowId == null) {
            openChat(context, contact)
            return
        }

        _isConnectingCall.value = "audio"
        viewModelScope.launch {
            delay(4000L)
            _isConnectingCall.value = null
        }
        try {
            val intent = createAudioCallIntent(targetPkg, rowId)
            callAutoHangupManager.markCallStarted()
            context.startActivity(intent)
            (context as? Activity)?.let {
                @Suppress("DEPRECATION")
                it.overridePendingTransition(0, 0)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error launching WhatsApp audio call", e)
            _isConnectingCall.value = null
            context.showSeniorBanner(R.string.calma_wa_call_error, style = SeniorBannerStyle.Error)
        }
    }

    fun launchVideoCall(context: Context, contact: WhatsAppContact) {
        val targetPkg = AudioRecorderHelper.getInstalledWhatsAppPackage(context)
        if (targetPkg == null) {
            context.showSeniorBanner(R.string.calma_wa_not_installed, style = SeniorBannerStyle.Warning)
            return
        }

        val rowId = contact.getVideoCallDataRowId(targetPkg)
        if (rowId == null) {
            openChat(context, contact)
            return
        }

        _isConnectingCall.value = "video"
        viewModelScope.launch {
            delay(4000L)
            _isConnectingCall.value = null
        }
        try {
            val intent = createVideoCallIntent(targetPkg, rowId)
            callAutoHangupManager.markCallStarted()
            context.startActivity(intent)
            (context as? Activity)?.let {
                @Suppress("DEPRECATION")
                it.overridePendingTransition(0, 0)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error launching WhatsApp video call", e)
            _isConnectingCall.value = null
            context.showSeniorBanner(R.string.calma_wa_call_error, style = SeniorBannerStyle.Error)
        }
    }

    private fun matchUnreadCount(contact: WhatsAppContact, unreadMap: Map<String, Int>): Int {
        if (unreadMap.isEmpty()) return 0

        // Direct name match
        val byName = unreadMap[contact.name]
        if (byName != null) return byName

        // U-18: exact name, or a confirmed number match. NO substring matching.
        //
        // The old fuzzy rule matched in both directions, so "Ana" collided with "Ana María" and
        // with "Mariana": the badge landed on the wrong contact, and tapping that contact cleared
        // a count that was never theirs -- leaving the real unread badge stuck on someone the
        // senior had already read. A wrong badge is worse than no badge here: it sends the user to
        // the wrong conversation.
        for ((sender, count) in unreadMap) {
            val senderDigits = sender.filter { it.isDigit() }
            if (senderDigits.length >= PhoneNumberMatcher.MIN_INDEXABLE_DIGITS &&
                PhoneNumberMatcher.normalize(senderDigits) == PhoneNumberMatcher.normalize(contact.phoneE164)
            ) {
                return count
            }
        }

        return 0
    }

    override fun onCleared() {
        super.onCleared()
        recordingTickerJob?.cancel()
        amplitudeSamplerJob?.cancel()
        audioRecorderHelper.cancelRecording()
    }

    fun onContactOpened(contact: WhatsAppContact) {
        CalmaWaNotificationService.clearCount(contact.name)
        val digits = contact.phoneE164.filter { it.isDigit() }
        if (digits.isNotBlank()) {
            CalmaWaNotificationService.clearCount(digits)
        }
    }

    // --- Direct WhatsApp Navigation --------------------------------------------------------------

    /**
     * Opens WhatsApp application directly using the standard Android package launch intent.
     */
    /**
     * Opens WhatsApp on its conversation list.
     *
     * F-09: this used to name "com.whatsapp" and "com.whatsapp.w4b" itself, a third place that
     * decided which WhatsApp is installed, and it disagreed with the other two -- the deeplink
     * path resolves the package properly, so a Business-only phone could open a chat with a
     * contact but not reach the chat list. The resolution happens once, in AudioRecorderHelper.
     */
    fun openWhatsAppChatsTab(context: Context) = Companion.openWhatsAppChatsTab(context)

    companion object {
        private const val TAG = "CalmaWaViewModel"

        /**
         * Opens WhatsApp on its conversation list without a ViewModel.
         *
         * M-06: this is also the whole of Calma WA when Premium is not unlocked -- the Home tile
         * becomes a plain shortcut to WhatsApp, which is what the phone had before Calma.
         */
        fun openWhatsAppChatsTab(context: Context) {
            val targetPkg = AudioRecorderHelper.getInstalledWhatsAppPackage(context)
            if (targetPkg == null) {
                context.showSeniorBanner(R.string.calma_wa_not_installed, style = SeniorBannerStyle.Warning)
                return
            }

            val launchIntent = context.packageManager.getLaunchIntentForPackage(targetPkg)
            try {
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    context.startActivity(launchIntent)
                } else {
                    context.startActivity(createOpenChatsIntent(context))
                }
            } catch (e: Exception) {
                Log.e(TAG, "Could not open the WhatsApp chat list", e)
                context.showSeniorBanner(R.string.calma_wa_not_installed, style = SeniorBannerStyle.Warning)
            }
        }

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as Application
                val calmaWa = CalmaWaContainer.getInstance(app)
                val appContainer = (app as? AppContainerProvider)?.container
                    ?: org.calmaphone.app.core.di.DefaultAppContainer(app)
                CalmaWaViewModel(
                    application = app,
                    repository = calmaWa.repository,
                    callAutoHangupManager = calmaWa.callAutoHangupManager,
                    pinSecurityManager = appContainer.pinSecurityManager
                )
            }
        }

        /**
         * Builds standard launch intent for WhatsApp.
         */
        fun createOpenChatsIntent(context: Context? = null): Intent {
            val targetPkg = if (context != null) {
                AudioRecorderHelper.getInstalledWhatsAppPackage(context) ?: "com.whatsapp"
            } else {
                "com.whatsapp"
            }
            return Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://app")).apply {
                setPackage(targetPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        /**
         * Builds audio call intent matching target WhatsApp package and MIME.
         */
        fun createAudioCallIntent(targetPkg: String, rowId: Long): Intent {
            val contactUri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, rowId)
            val mimeType = CalmaWaRepository.getVoipCallMimeType(targetPkg)
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contactUri, mimeType)
                setPackage(targetPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
        }

        /**
         * Builds video call intent matching target WhatsApp package and MIME.
         */
        fun createVideoCallIntent(targetPkg: String, rowId: Long): Intent {
            val contactUri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, rowId)
            val mimeType = CalmaWaRepository.getVideoCallMimeType(targetPkg)
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contactUri, mimeType)
                setPackage(targetPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
        }
    }
}

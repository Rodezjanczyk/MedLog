package pl.medlog.ui.scan

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.medlog.data.MedlogRepository
import pl.medlog.data.seed.SeedGtins
import pl.medlog.scan.GtinStore
import pl.medlog.scan.LabelScanner
import pl.medlog.scan.PhotoStore
import pl.medlog.scan.ScanFindings

class ScanViewModel(
    private val scanner: LabelScanner,
    private val photoStore: PhotoStore,
    private val gtinStore: GtinStore,
    private val repository: MedlogRepository,
    private val onFindings: (ScanFindings) -> Unit,
) : ViewModel() {

    sealed interface State {
        data object Camera : State
        data object Analyzing : State
        data class Done(val findings: ScanFindings) : State
    }

    private val _state = MutableStateFlow<State>(State.Camera)
    val state: StateFlow<State> = _state.asStateFlow()

    fun analyze(bitmap: Bitmap) {
        _state.value = State.Analyzing
        viewModelScope.launch {
            val findings = withContext(Dispatchers.Default) {
                val photoHash = runCatching { photoStore.save(bitmap) }.getOrNull()
                val raw = runCatching { scanner.scan(bitmap) }.getOrDefault(ScanFindings())
                val learned = runCatching { gtinStore.learned() }.getOrDefault(emptyMap())
                val profileId = raw.gtin?.let { SeedGtins.lookup(it, learned) }
                    ?: raw.modelGuess?.let { guess ->
                        repository.profiles.value.firstOrNull { it.model.equals(guess, ignoreCase = true) }?.id
                    }
                raw.copy(photoHash = photoHash, matchedProfileId = profileId)
            }
            _state.value = State.Done(findings)
        }
    }

    fun retry() {
        _state.value = State.Camera
    }

    fun accept() {
        val done = _state.value as? State.Done ?: return
        onFindings(done.findings)
    }

    /** If the box had an unknown GTIN and the user later picks a profile, teach the app. */
    fun linkGtinIfUnknown(profileId: String) {
        val done = _state.value as? State.Done ?: return
        val gtin = done.findings.gtin ?: return
        if (done.findings.matchedProfileId == null) {
            viewModelScope.launch { gtinStore.link(gtin, profileId) }
        }
    }
}

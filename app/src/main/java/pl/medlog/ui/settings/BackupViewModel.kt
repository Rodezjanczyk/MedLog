package pl.medlog.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pl.medlog.sync.backup.BackupError
import pl.medlog.sync.backup.BackupException
import pl.medlog.sync.backup.BackupFile
import pl.medlog.sync.backup.BackupManager
import java.time.LocalDateTime

/** Export / import of the `.medlog` file: one small state machine driving the dialogs. */
class BackupViewModel(private val backup: BackupManager) : ViewModel() {

    sealed interface Ui {
        data object Idle : Ui
        data object AskExportPassword : Ui
        /** Password accepted; the screen opens the system "save as" picker with this name. */
        data class PickExportFile(val fileName: String) : Ui
        data class Working(val text: String) : Ui
        data class ExportDone(val summary: BackupManager.ExportSummary) : Ui
        data class AskImportPassword(val source: Uri, val error: String? = null) : Ui
        data class Preview(val prepared: BackupManager.PreparedImport) : Ui
        data class ImportDone(val summary: BackupManager.ImportSummary) : Ui
        data class Failed(val text: String) : Ui
    }

    private val _ui = MutableStateFlow<Ui>(Ui.Idle)
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    /** Held only between the password dialog and the file picker, then wiped. */
    private var exportPassword: CharArray? = null

    fun startExport() {
        _ui.value = Ui.AskExportPassword
    }

    fun exportPasswordChosen(password: CharArray) {
        exportPassword = password
        _ui.value = Ui.PickExportFile(BackupFile.fileName(LocalDateTime.now()))
    }

    /** Moves off [Ui.PickExportFile] so a recreated screen doesn't open the picker twice. */
    fun exportPickerOpened() {
        if (_ui.value is Ui.PickExportFile) _ui.value = Ui.Working("Wybierz, gdzie zapisać plik…")
    }

    fun exportTargetChosen(target: Uri?) {
        val password = exportPassword
        exportPassword = null
        if (target == null || password == null) {
            password?.fill('\u0000')
            _ui.value = Ui.Idle
            return
        }
        _ui.value = Ui.Working("Szyfruję i zapisuję kopię…")
        viewModelScope.launch {
            _ui.value = try {
                Ui.ExportDone(backup.export(target, password))
            } catch (e: Exception) {
                Ui.Failed("Nie udało się zapisać kopii: ${e.message ?: e.javaClass.simpleName}")
            } catch (e: OutOfMemoryError) {
                Ui.Failed("Za mało pamięci telefonu na kopię. Zamknij inne aplikacje i spróbuj ponownie.")
            } finally {
                password.fill('\u0000')
            }
        }
    }

    fun importSourceChosen(source: Uri?) {
        _ui.value = if (source == null) Ui.Idle else Ui.AskImportPassword(source)
    }

    fun importPasswordEntered(source: Uri, password: CharArray) {
        _ui.value = Ui.Working("Odszyfrowuję kopię…")
        viewModelScope.launch {
            _ui.value = try {
                Ui.Preview(backup.prepareImport(source, password))
            } catch (e: BackupException) {
                if (e.error == BackupError.WRONG_PASSWORD_OR_CORRUPT) Ui.AskImportPassword(source, e.error.plMessage)
                else Ui.Failed(e.error.plMessage)
            } catch (e: Exception) {
                Ui.Failed("Nie udało się odczytać kopii: ${e.message ?: e.javaClass.simpleName}")
            } catch (e: OutOfMemoryError) {
                Ui.Failed("Za mało pamięci telefonu, żeby odczytać tę kopię.")
            } finally {
                password.fill('\u0000')
            }
        }
    }

    fun confirmImport() {
        val preview = _ui.value as? Ui.Preview ?: return
        _ui.value = Ui.Working("Importuję…")
        viewModelScope.launch {
            _ui.value = try {
                Ui.ImportDone(backup.applyImport(preview.prepared))
            } catch (e: Exception) {
                Ui.Failed("Import przerwany: ${e.message ?: e.javaClass.simpleName}")
            } catch (e: OutOfMemoryError) {
                Ui.Failed("Import przerwany: za mało pamięci telefonu.")
            }
        }
    }

    fun dismiss() {
        if (_ui.value is Ui.Preview) backup.discardImport()
        exportPassword?.fill('\u0000')
        exportPassword = null
        _ui.value = Ui.Idle
    }

    override fun onCleared() {
        exportPassword?.fill('\u0000')
        backup.discardImport()
    }
}

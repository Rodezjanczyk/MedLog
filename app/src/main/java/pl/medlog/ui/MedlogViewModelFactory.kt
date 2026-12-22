package pl.medlog.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import pl.medlog.di.AppContainer
import pl.medlog.ui.add.AddPlacementViewModel
import pl.medlog.ui.detail.PlacementDetailViewModel
import pl.medlog.ui.edit.EditPlacementViewModel
import pl.medlog.ui.history.HistoryViewModel
import pl.medlog.ui.scan.ScanViewModel
import pl.medlog.ui.settings.BackupViewModel
import pl.medlog.ui.settings.SettingsViewModel
import pl.medlog.ui.stats.StatsViewModel
import pl.medlog.ui.today.TodayViewModel

class MedlogViewModelFactory(
    private val container: AppContainer,
    private val arg: String? = null,
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(TodayViewModel::class.java) ->
            TodayViewModel(container.repository)

        modelClass.isAssignableFrom(AddPlacementViewModel::class.java) ->
            AddPlacementViewModel(container.repository, container.gtinStore, container.settingsStore, arg.orEmpty())

        modelClass.isAssignableFrom(HistoryViewModel::class.java) ->
            HistoryViewModel(container.repository)

        modelClass.isAssignableFrom(StatsViewModel::class.java) ->
            StatsViewModel(container.repository)

        modelClass.isAssignableFrom(PlacementDetailViewModel::class.java) ->
            PlacementDetailViewModel(container.repository, arg.orEmpty())

        modelClass.isAssignableFrom(EditPlacementViewModel::class.java) ->
            EditPlacementViewModel(container.repository, container.settingsStore, arg.orEmpty())

        modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
            SettingsViewModel(container.settingsStore, container.reminderScheduler)

        modelClass.isAssignableFrom(ScanViewModel::class.java) ->
            ScanViewModel(
                scanner = container.labelScanner,
                photoStore = container.photoStore,
                gtinStore = container.gtinStore,
                repository = container.repository,
                onFindings = { container.scanInbox.value = it },
            )

        modelClass.isAssignableFrom(pl.medlog.ui.setup.SetupViewModel::class.java) ->
            pl.medlog.ui.setup.SetupViewModel(container.settingsStore, container.reminderScheduler, arg.orEmpty())

        modelClass.isAssignableFrom(BackupViewModel::class.java) ->
            BackupViewModel(container.backupManager)

        else -> error("Unknown ViewModel: ${modelClass.name}")
    } as T
}

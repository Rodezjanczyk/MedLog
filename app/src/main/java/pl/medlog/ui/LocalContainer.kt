package pl.medlog.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import pl.medlog.MedlogApp
import pl.medlog.di.AppContainer

@Composable
fun rememberContainer(): AppContainer =
    (LocalContext.current.applicationContext as MedlogApp).container

/** Builds a screen ViewModel via [MedlogViewModelFactory], keyed so route args don't collide. */
@Composable
inline fun <reified VM : ViewModel> medlogViewModel(arg: String? = null): VM {
    val container = rememberContainer()
    return viewModel(
        key = VM::class.qualifiedName + (arg?.let { ":$it" } ?: ""),
        factory = MedlogViewModelFactory(container, arg),
    )
}

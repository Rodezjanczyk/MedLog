package pl.medlog.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.medlog.scan.ScanFindings
import pl.medlog.ui.common.LabeledValue
import pl.medlog.ui.medlogViewModel

@Composable
fun ScanScreen(
    onClose: () -> Unit,
    onAccepted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: ScanViewModel = medlogViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCamera = it
    }
    LaunchedEffect(Unit) { if (!hasCamera) askCamera.launch(Manifest.permission.CAMERA) }

    Box(modifier.fillMaxSize()) {
        when (val s = state) {
            is ScanViewModel.State.Camera -> {
                if (hasCamera) {
                    CameraCapture(onCaptured = vm::analyze)
                } else {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Potrzebny dostęp do aparatu, żeby zeskanować etykietę.")
                        OutlinedButton(onClick = { askCamera.launch(Manifest.permission.CAMERA) }) {
                            Text("Zezwól na aparat")
                        }
                        OutlinedButton(onClick = onClose) { Text("Wpisz ręcznie") }
                    }
                }
            }

            ScanViewModel.State.Analyzing -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator()
            }

            is ScanViewModel.State.Done -> ResultPanel(
                findings = s.findings,
                onUse = { vm.accept(); onAccepted() },
                onRetry = vm::retry,
                onManual = onClose,
            )
        }
    }
}

@Composable
private fun CameraCapture(onCaptured: (Bitmap) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        }
    }
    DisposableEffect(lifecycleOwner) {
        controller.bindToLifecycle(lifecycleOwner)
        onDispose { controller.unbind() }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PreviewView(ctx).apply {
                    this.controller = controller
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
            },
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Ustaw etykietę w kadrze — kod kreskowy i tekst.",
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = {
                controller.takePicture(
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            val bmp = image.toBitmapRotated()
                            image.close()
                            onCaptured(bmp)
                        }

                        override fun onError(exception: ImageCaptureException) {
                            // stay on camera; user can retry
                        }
                    },
                )
            }) { Text("Zeskanuj") }
        }
    }
}

@Composable
private fun ResultPanel(
    findings: ScanFindings,
    onUse: () -> Unit,
    onRetry: () -> Unit,
    onManual: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Odczytano z etykiety", style = MaterialTheme.typography.titleLarge)
            if (!findings.hasAnything) {
                Text("Nie udało się odczytać danych. Spróbuj ponownie lub wpisz ręcznie.")
            } else {
                LabeledValue("GTIN", findings.gtin)
                LabeledValue("LOT", findings.lot)
                LabeledValue("SN", findings.serialNumber)
                LabeledValue("Ważność", findings.expiryDate)
                LabeledValue("Data produkcji", findings.productionDate)
                LabeledValue("REF (OCR)", findings.refNumber)
                LabeledValue("Produkt (OCR)", findings.modelGuess)
                LabeledValue(
                    "Profil",
                    if (findings.matchedProfileId != null) "rozpoznany po kodzie" else "wybierz na następnym ekranie",
                )
                if (findings.photoHash != null) {
                    Text("Zdjęcie etykiety zapisane.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Button(onClick = onUse, modifier = Modifier.fillMaxWidth()) { Text("Użyj tych danych") }
            OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Skanuj ponownie") }
            OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) { Text("Wpisz ręcznie") }
        }
    }
}

private fun ImageProxy.toBitmapRotated(): Bitmap {
    val bitmap = toBitmap()
    val deg = imageInfo.rotationDegrees
    if (deg == 0) return bitmap
    val m = Matrix().apply { postRotate(deg.toFloat()) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
}

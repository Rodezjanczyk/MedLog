package pl.medlog.scan

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Runs on-device barcode + text recognition over a captured label image and merges the two. */
class LabelScanner {

    private val barcodeClient = BarcodeScanning.getClient()
    private val textClient = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun scan(bitmap: Bitmap): ScanFindings {
        val image = InputImage.fromBitmap(bitmap, 0)

        val barcodes: List<Barcode> = await { barcodeClient.process(image) }
        val gs1 = barcodes.asSequence()
            .mapNotNull { it.rawValue }
            .map { Gs1Parser.parse(it) }
            .firstOrNull { !it.isEmpty }

        val ocrText = runCatching { await { textClient.process(image) }.text }.getOrDefault("")
        val ocr = if (ocrText.isNotBlank()) LabelTextParser.parse(ocrText) else null

        var findings = ScanFindings.merge(gs1, ocr).copy(ocrText = ocrText.ifBlank { null })

        // if a barcode existed but wasn't GS1, still keep its raw text for the record
        if (findings.barcodeRaw == null) {
            barcodes.firstOrNull()?.rawValue?.let { findings = findings.copy(barcodeRaw = it) }
        }
        return findings
    }

    private suspend fun <T> await(start: () -> com.google.android.gms.tasks.Task<T>): T =
        suspendCancellableCoroutine { cont ->
            start()
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
}

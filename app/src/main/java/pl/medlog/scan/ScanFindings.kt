package pl.medlog.scan

/** What a scan of a label produced — barcode and/or OCR, already merged. */
data class ScanFindings(
    val gtin: String? = null,
    val lot: String? = null,
    val serialNumber: String? = null,
    val expiryDate: String? = null,
    val productionDate: String? = null,
    val refNumber: String? = null,
    val modelGuess: String? = null,
    val matchedProfileId: String? = null,
    val barcodeRaw: String? = null,
    val ocrText: String? = null,
    val photoHash: String? = null,
) {
    val hasAnything: Boolean
        get() = listOf(gtin, lot, serialNumber, expiryDate, refNumber).any { it != null }

    companion object {
        fun merge(barcode: Gs1Parser.Result?, ocr: LabelTextParser.Result?): ScanFindings = ScanFindings(
            gtin = barcode?.gtin ?: ocr?.gtin,
            lot = barcode?.lot ?: ocr?.lot,
            serialNumber = barcode?.serial ?: ocr?.serial,
            expiryDate = barcode?.expiryDate ?: ocr?.expiryDate,
            productionDate = barcode?.productionDate ?: ocr?.productionDate,
            refNumber = ocr?.refNumber,
            modelGuess = ocr?.modelGuess,
            barcodeRaw = barcode?.raw?.takeIf { it.isNotBlank() },
        )
    }
}

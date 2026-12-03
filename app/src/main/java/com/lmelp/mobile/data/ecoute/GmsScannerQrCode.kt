package com.lmelp.mobile.data.ecoute

import android.content.Context
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Scan du QR code par Google Code Scanner (issue #209) : l'interface de scan est fournie
 * par les services Google Play, donc ni permission caméra ni modèle ML Kit embarqué.
 * Le module de scan est téléchargé par les services Google Play au premier usage.
 */
class GmsScannerQrCode(private val context: Context) : ScannerQrCode {

    override suspend fun scanner(): ResultatScan {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        val client = try {
            GmsBarcodeScanning.getClient(context, options)
        } catch (e: RuntimeException) {
            return ResultatScan.Indisponible
        }
        return suspendCancellableCoroutine { suite ->
            client.startScan()
                .addOnSuccessListener { barcode ->
                    // Un QR code sans texte est traité comme un QR code étranger.
                    if (suite.isActive) suite.resume(ResultatScan.Lu(barcode.rawValue.orEmpty()))
                }
                .addOnCanceledListener { if (suite.isActive) suite.resume(ResultatScan.Annule) }
                .addOnFailureListener { if (suite.isActive) suite.resume(ResultatScan.Indisponible) }
        }
    }
}

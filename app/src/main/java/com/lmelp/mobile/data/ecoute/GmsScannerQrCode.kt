package com.lmelp.mobile.data.ecoute

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Scan du QR code par Google Code Scanner (issue #209) : l'interface de scan est fournie
 * par les services Google Play, donc ni permission caméra ni modèle ML Kit embarqué.
 * Le module de scan est téléchargé par les services Google Play au premier usage.
 *
 * Construit avec l'activité au moment du tap, comme dans les exemples de Google
 * (`GmsBarcodeScanning.getClient(this)` depuis une activité) : la doc ne dit pas qu'un
 * contexte applicatif suffit. Le ViewModel ne garde pas ce scanner, seulement le temps du scan.
 */
class GmsScannerQrCode(private val activite: Activity) : ScannerQrCode {

    override suspend fun scanner(): ResultatScan {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        val client = try {
            GmsBarcodeScanning.getClient(activite, options)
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

/** Scanner de l'activité qui affiche [context] ; indisponible s'il n'y en a pas. */
fun scannerQrCodeDepuis(context: Context): ScannerQrCode {
    var courant: Context? = context
    while (courant is ContextWrapper) {
        if (courant is Activity) return GmsScannerQrCode(courant)
        courant = courant.baseContext
    }
    return ScannerQrCode { ResultatScan.Indisponible }
}

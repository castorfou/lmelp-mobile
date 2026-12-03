package com.lmelp.mobile.data.ecoute

/** Résultat d'un scan de QR code (issue #209). */
sealed interface ResultatScan {
    /** Texte brut lu dans le QR code. */
    data class Lu(val texte: String) : ResultatScan

    /** L'auditeur a quitté le scanner sans rien lire. */
    data object Annule : ResultatScan

    /** Scanner absent ou en échec (services Google Play, module de scan). */
    data object Indisponible : ResultatScan
}

/**
 * Scanner du QR code de la clé d'écoute (issue #209). Implémenté par
 * `GmsScannerQrCode` (Google Code Scanner) ; injectable pour tester le ViewModel
 * sans services Google Play.
 */
fun interface ScannerQrCode {
    suspend fun scanner(): ResultatScan
}

/** Scanner par défaut quand aucun n'est fourni. */
val scannerIndisponible = ScannerQrCode { ResultatScan.Indisponible }

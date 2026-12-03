package com.lmelp.mobile.data.ecoute

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lmelp.mobile.LmelpApp
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

private const val TRAVAIL_RENVOI = "renvoi_signalements"

/**
 * Renvoi de la file des signalements (issue #203), lancé par WorkManager dès qu'un réseau
 * est connecté. La clé d'écoute est relue ici, au moment du renvoi : elle a pu changer
 * depuis le signalement. Réessai (backoff exponentiel) tant qu'il reste des 429/502/503/504/coupures.
 */
class RenvoiSignalementsWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as LmelpApp
        val cle = app.userPreferencesRepository.cleEcoute.first()
        return if (app.fileSignalements.renvoyer(cle)) Result.retry() else Result.success()
    }
}

/**
 * Planifie un renvoi sous contrainte réseau. APPEND_OR_REPLACE et pas KEEP : un renvoi en cours
 * a pu lire la file avant l'ajout du nouveau signalement, qui serait sinon oublié.
 */
fun planifierRenvoiSignalements(context: Context) {
    val requete = OneTimeWorkRequestBuilder<RenvoiSignalementsWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()
    WorkManager.getInstance(context)
        .enqueueUniqueWork(TRAVAIL_RENVOI, ExistingWorkPolicy.APPEND_OR_REPLACE, requete)
}

package com.lmelp.mobile

import android.os.Bundle
import androidx.media3.common.PlaybackException
import org.mockito.kotlin.mock

/**
 * `PlaybackException` construite sans `SystemClock` d'Android (non disponible en test unitaire) :
 * le constructeur public lit l'horloge, celui-ci prend l'horodatage en paramètre.
 */
class ErreurLectureFactice(cause: Throwable?, code: Int) :
    PlaybackException("erreur de test", cause, code, mock<Bundle>(), 0L)

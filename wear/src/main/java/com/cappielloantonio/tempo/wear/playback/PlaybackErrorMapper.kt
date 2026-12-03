package com.cappielloantonio.tempo.wear.playback

import androidx.media3.common.PlaybackException

/** Errore di riproduzione già tradotto per la UI: nessun codice Media3 arriva allo schermo. */
enum class PlaybackFailure {
    NETWORK,
    UNSUPPORTED,
    MISSING_FILE,
    CORRUPTED,
    UNKNOWN,
}

object PlaybackErrorMapper {

    fun map(error: PlaybackException): PlaybackFailure = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        -> PlaybackFailure.NETWORK

        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        -> PlaybackFailure.UNSUPPORTED

        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        -> PlaybackFailure.MISSING_FILE

        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        -> PlaybackFailure.CORRUPTED

        else -> PlaybackFailure.UNKNOWN
    }
}

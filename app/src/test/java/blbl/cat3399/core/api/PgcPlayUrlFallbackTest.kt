package blbl.cat3399.core.api

import blbl.cat3399.core.api.video.VideoPlayKind
import blbl.cat3399.core.api.video.VideoPlayRequest
import blbl.cat3399.core.api.video.shouldFallbackToAppPgcPlayUrl
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PgcPlayUrlFallbackTest {
    @Test
    fun deviceEncryptionRejectionFallsBackOnlyForPgcPlayback() {
        val error = BiliApiException(apiCode = 6002007, apiMessage = "fixture")

        assertTrue(shouldFallbackToAppPgcPlayUrl(VideoPlayRequest(kind = VideoPlayKind.PGC, epId = 100L), error))
        assertFalse(shouldFallbackToAppPgcPlayUrl(VideoPlayRequest(kind = VideoPlayKind.PGC), error))
        assertFalse(shouldFallbackToAppPgcPlayUrl(VideoPlayRequest(kind = VideoPlayKind.UGC), error))
        assertFalse(
            shouldFallbackToAppPgcPlayUrl(
                VideoPlayRequest(kind = VideoPlayKind.PGC, epId = 100L),
                BiliApiException(apiCode = -404, apiMessage = "fixture"),
            ),
        )
    }
}

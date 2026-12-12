package blbl.cat3399.core.image

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedImageRequestsTest {
    @Test
    fun sameCoverIsDecodedOnceWhileOneOfTwoViewsIsRecycled() = runTest {
        val requests = SharedImageRequests<String>(this)
        val ready = CompletableDeferred<Unit>()
        var count = 0
        val decode: suspend () -> String = {
            count++
            ready.await()
            "bitmap"
        }
        val first = async { requests.load("cover@512", decode) }
        val second = async { requests.load("cover@512", decode) }
        testScheduler.runCurrent()
        first.cancelAndJoin()
        ready.complete(Unit)
        assertEquals("bitmap", second.await())
        assertEquals(1, count)
    }

    @Test
    fun lastReaderCancelsWorkAndAllowsRetry() = runTest {
        val requests = SharedImageRequests<String>(this)
        var stopped = false
        val first = async {
            requests.load("cover@512") {
                try {
                    awaitCancellation()
                } finally {
                    stopped = true
                }
            }
        }
        testScheduler.runCurrent()
        assertEquals("thumbnail", requests.load("cover@128") { "thumbnail" })
        first.cancelAndJoin()
        testScheduler.runCurrent()
        assertTrue(stopped)
        assertEquals("retry", requests.load("cover@512") { "retry" })
    }
}

package blbl.cat3399.core.image

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/** Accessed on the UI dispatcher. Rebinding one view must not cancel another view's cover. */
internal class SharedImageRequests<T>(private val scope: CoroutineScope) {
    private class Request<T>(val result: Deferred<T>, var readers: Int = 0)
    private val pending = mutableMapOf<String, Request<T>>()

    suspend fun load(key: String, decode: suspend () -> T): T {
        val request = pending.getOrPut(key) { Request(scope.async { decode() }) }
        request.readers++
        try {
            return request.result.await()
        } finally {
            if (--request.readers == 0) {
                pending.remove(key)
                request.result.cancel()
            }
        }
    }
}

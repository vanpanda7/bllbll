package blbl.cat3399.core.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class SearchApiTest {
    @Test
    fun verificationResponseIsNotAnEmptyResultAndDoesNotLeakInErrors() {
        val required = assertThrows(SearchVerificationRequired::class.java) {
            SearchApi.checkVerification(0, "fixture")
        }
        assertFalse(required.stackTraceToString().contains("fixture"))
    }

    @Test
    fun ordinaryEmptyResultsAndPlayableResultsAreAccepted() {
        SearchApi.checkVerification(0, "")
        SearchApi.checkVerification(0, "   ")
        SearchApi.checkVerification(12, "fixture")
    }
}

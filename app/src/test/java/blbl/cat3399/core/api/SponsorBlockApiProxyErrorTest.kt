package blbl.cat3399.core.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The segment service answers "no segments" with 404 + an empty/JSON body, while a CDN that has no
 * route for the api path answers 404 with its own HTML error page. Treating the latter as "no
 * segments" is what made an unreachable server look like a video without segments, so this
 * distinction is load bearing.
 */
class SponsorBlockApiProxyErrorTest {
    @Test
    fun html_error_page_should_be_recognised() {
        assertTrue(
            SponsorBlockApi.isProxyErrorPage(
                "<html>\n<head><title>404 Not Found</title></head>\n<body>nginx</body>\n</html>",
            ),
        )
        assertTrue(SponsorBlockApi.isProxyErrorPage("\n\n   <!DOCTYPE html><html></html>"))
    }

    @Test
    fun api_level_404_bodies_should_not_be_mistaken_for_a_proxy_page() {
        // Matches what the public SponsorBlock API returns for an unknown video.
        assertFalse(SponsorBlockApi.isProxyErrorPage("Not Found"))
        assertFalse(SponsorBlockApi.isProxyErrorPage(""))
        assertFalse(SponsorBlockApi.isProxyErrorPage("   "))
        assertFalse(SponsorBlockApi.isProxyErrorPage("[]"))
        assertFalse(SponsorBlockApi.isProxyErrorPage("""{"code":404,"message":"not found"}"""))
    }
}

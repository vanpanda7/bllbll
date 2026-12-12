package blbl.cat3399.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regression tests for the grid column policy.
 *
 * The portrait override is the risky part: it must only ever take effect in portrait and must
 * never leak into the landscape/TV defaults.
 */
class GridSpanPolicyTest {
    @Test
    fun resolveFixed_should_use_width_buckets_when_nothing_overrides() {
        assertEquals(4, GridSpanPolicy.resolveFixedSpanCount(widthDp = 1200f, overrideSpanCount = 0))
        assertEquals(3, GridSpanPolicy.resolveFixedSpanCount(widthDp = 900f, overrideSpanCount = 0))
        assertEquals(2, GridSpanPolicy.resolveFixedSpanCount(widthDp = 600f, overrideSpanCount = 0))
    }

    @Test
    fun resolveFixed_should_prefer_the_explicit_override_and_clamp_it() {
        assertEquals(5, GridSpanPolicy.resolveFixedSpanCount(widthDp = 1200f, overrideSpanCount = 5))
        assertEquals(6, GridSpanPolicy.resolveFixedSpanCount(widthDp = 1200f, overrideSpanCount = 99))
        // A non-positive override means "not configured", so the width bucket applies instead.
        assertEquals(4, GridSpanPolicy.resolveFixedSpanCount(widthDp = 1200f, overrideSpanCount = -3))
    }

    @Test
    fun resolveFixed_should_let_the_portrait_override_win() {
        assertEquals(
            2,
            GridSpanPolicy.resolveFixedSpanCount(
                widthDp = 1200f,
                overrideSpanCount = 5,
                portraitOverrideSpanCount = 2,
            ),
        )
    }

    @Test
    fun resolveFixed_should_ignore_a_disabled_or_invalid_portrait_override() {
        assertEquals(
            5,
            GridSpanPolicy.resolveFixedSpanCount(
                widthDp = 1200f,
                overrideSpanCount = 5,
                portraitOverrideSpanCount = 0,
            ),
        )
        assertEquals(
            5,
            GridSpanPolicy.resolveFixedSpanCount(
                widthDp = 1200f,
                overrideSpanCount = 5,
                portraitOverrideSpanCount = 7,
            ),
        )
    }

    @Test
    fun resolveDynamic_should_prefer_its_own_override_over_the_global_one() {
        assertEquals(
            2,
            GridSpanPolicy.resolveDynamicSpanCount(
                widthDp = 1200f,
                dynamicOverrideSpanCount = 2,
                globalOverrideSpanCount = 5,
            ),
        )
        assertEquals(
            5,
            GridSpanPolicy.resolveDynamicSpanCount(
                widthDp = 1200f,
                dynamicOverrideSpanCount = 0,
                globalOverrideSpanCount = 5,
            ),
        )
    }

    @Test
    fun resolveDynamic_should_let_the_portrait_override_win() {
        assertEquals(
            3,
            GridSpanPolicy.resolveDynamicSpanCount(
                widthDp = 1200f,
                dynamicOverrideSpanCount = 2,
                globalOverrideSpanCount = 5,
                portraitOverrideSpanCount = 3,
            ),
        )
    }

    @Test
    fun resolveAuto_should_compute_from_width_and_respect_override() {
        assertEquals(
            4,
            GridSpanPolicy.resolveAutoSpanCount(widthDp = 840f, overrideSpanCount = 0, uiScale = 1f),
        )
        assertEquals(
            2,
            GridSpanPolicy.resolveAutoSpanCount(widthDp = 840f, overrideSpanCount = 2, uiScale = 1f),
        )
        assertEquals(
            3,
            GridSpanPolicy.resolveAutoSpanCount(
                widthDp = 840f,
                overrideSpanCount = 0,
                uiScale = 1f,
                portraitOverrideSpanCount = 3,
            ),
        )
    }

    @Test
    fun resolveAuto_should_survive_a_degenerate_ui_scale() {
        assertEquals(
            2,
            GridSpanPolicy.resolveAutoSpanCount(widthDp = 840f, overrideSpanCount = 0, uiScale = 0f),
        )
    }
}

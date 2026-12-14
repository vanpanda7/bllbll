package blbl.cat3399.feature.video

import androidx.core.view.isVisible
import blbl.cat3399.R
import blbl.cat3399.core.util.Format
import blbl.cat3399.databinding.ViewVideoPlayCountBinding

internal fun ViewVideoPlayCountBinding.bindPlayCount(views: Long?) {
    val count = views?.takeIf { it >= 0 }?.let(Format::count)
    root.isVisible = count != null
    tvView.text = count
    tvView.contentDescription = count?.let { root.context.getString(R.string.video_card_views, it) }
}

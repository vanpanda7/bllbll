package blbl.cat3399.feature.video

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import blbl.cat3399.R

/** Keep the author and play count readable when a grid changes column count. */
class VideoCardMetadataRow(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private val stats by lazy { findViewById<TextView>(R.id.tv_pubdate) }
    private var full = ""
    private var brief = ""
    private var fullWidth = 0f

    fun setStats(plays: String?, date: String) {
        brief = plays ?: date
        full = if (plays != null && date.isNotBlank()) "$plays · $date" else brief
        fullWidth = if (full == brief) 0f else stats.paint.measureText(full)
        stats.isVisible = brief.isNotBlank()
        updateText(width)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // RecyclerView can resize a cached card without binding it again.
        updateText(MeasureSpec.getSize(widthMeasureSpec))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun updateText(available: Int) {
        val label = if (fullWidth <= available * 0.68f) full else brief
        if (stats.text != label) stats.text = label
    }
}

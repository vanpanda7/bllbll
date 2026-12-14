package blbl.cat3399.feature.settings

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import org.junit.Assert.assertEquals
import org.junit.Test

class TvBackdropPickerTest {
    @Test
    fun initialFocusAndDeletedSelectionFallBackToFirstImage() {
        val photos = listOf(BackdropPhoto(12, "1.png"), BackdropPhoto(3, "2.jpg"))
        assertEquals(0, photos.focusIndex(null))
        assertEquals(0, photos.focusIndex(11))
    }

    @Test
    fun previewReturnsToTheSameMediaIdEvenWithDuplicateNamesAndNewPhotos() {
        val original = listOf(BackdropPhoto(42, "wall.png"), BackdropPhoto(13, "wall.png"))
        val refreshed = listOf(BackdropPhoto(99, "new.jpg")) + original
        assertEquals(2, refreshed.focusIndex(original[1].id))
    }

    @Test
    fun onlyRequestsPhotoPermissionsAvailableOnTheTv() {
        assertEquals(listOf(READ_EXTERNAL_STORAGE), backdropPermissions(32).toList())
        assertEquals(listOf(READ_MEDIA_IMAGES), backdropPermissions(33).toList())
        assertEquals(
            listOf(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED),
            backdropPermissions(34).toList(),
        )
    }
}

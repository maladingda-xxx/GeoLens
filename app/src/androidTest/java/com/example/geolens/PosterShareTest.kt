package com.example.geolens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.geolens.domain.Source
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.ui.shareIntent
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PosterShareTest {
    @Test fun readableJpegWithTemporaryReadPermission() {
        val activity = InstrumentationRegistry.getInstrumentation().targetContext
        val result = Analysis(ObservationCategory.UNKNOWN, "观察", listOf("测试"), emptyList(),
            "待确认", "补拍", false, Source.LOCAL)
        val poster = Bitmap.createBitmap(120,160,Bitmap.Config.ARGB_8888)
        val intent = shareIntent(activity, result, poster)
        Assert.assertEquals("image/jpeg", intent.type)
        Assert.assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        val uri = intent.clipData!!.getItemAt(0).uri!!
        Assert.assertEquals("content", uri.scheme)
        Assert.assertEquals("com.example.geolens.posters", uri.authority)
        activity.contentResolver.openInputStream(uri)!!.use {
            Assert.assertEquals(120, BitmapFactory.decodeStream(it)!!.width)
        }
        Assert.assertFalse(intent.hasExtra(Intent.EXTRA_TEXT))
    }
}

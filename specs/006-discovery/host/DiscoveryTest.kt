package com.example.geolens

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.example.geolens.domain.*
import com.example.geolens.feature.lens.LensViewModel
import com.example.geolens.ui.renderPoster
import com.example.geolens.ui.shareIntent
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], shadows = [FileOps::class], qualifiers = "zh-rCN-w390dp-h844dp-normal-port-xhdpi")
class DiscoveryTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun managedReceiverDefaultsAndOfflinePreference() {
        val app = rule.activity.application as GeoLensApplication
        val root = "https://pilot.example.invalid/"
        val prefs = com.example.geolens.data.preferences.PreferencesStore(app, root)
        Assert.assertEquals(root, prefs.read().gatewayUrl)
        Assert.assertFalse(prefs.read().usePersonalKey)
        Assert.assertEquals(RunMode.ONLINE, prefs.read().mode)
        val gateway = com.example.geolens.data.ai.GatewaySession()
        val vm = rule.runOnIdle { com.example.geolens.feature.profile.ProfileViewModel(prefs, gateway, app.graph.missions) }
        Assert.assertEquals(root, gateway.configuredReceiver()?.root)
        Assert.assertTrue(vm.state.value.canCheck)
        rule.runOnIdle { vm.setMode(RunMode.LOCAL) }
        Assert.assertEquals(RunMode.LOCAL, prefs.read().mode)
        Assert.assertEquals(RunMode.LOCAL, gateway.currentMode())
    }

    private fun screen(name: String) {
        rule.waitForIdle()
        Thread.sleep(250)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(view.width,view.height,android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnIdle { view.draw(android.graphics.Canvas(bitmap)) }
        val dir = File(requireNotNull(System.getProperty("geolens.preview.dir"))).apply { mkdirs() }
        File(dir, "screen-" + name + ".png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
    }

    @Test fun nearbyUsesSystemFixAndDropsItWhenRevoked() {
        val app = rule.activity.application as GeoLensApplication
        val access = android.Manifest.permission.ACCESS_COARSE_LOCATION
        val shadow = org.robolectric.Shadows.shadowOf(app)
        val system = org.robolectric.Shadows.shadowOf(app.getSystemService(android.location.LocationManager::class.java)!!)
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)["map", com.example.geolens.feature.map.MapViewModel::class.java] }
        val provider = android.location.LocationManager.NETWORK_PROVIDER
        rule.runOnIdle {
            shadow.grantPermissions(access)
            system.setLocationEnabled(true)
            system.setProviderEnabled(provider, true)
        }
        fun move(lat: Double, lon: Double, expected: String) {
            rule.runOnIdle {
                val position = android.location.Location(provider).apply {
                    latitude = lat
                    longitude = lon
                    time = System.currentTimeMillis()
                    elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
                    accuracy = 250f
                }
                system.simulateLocation(provider, position)
                vm.locateOnce()
            }
            rule.waitForIdle()
            rule.waitUntil(2500) { !vm.state.value.locating }
            Assert.assertNull(vm.state.value.positionError)
            Assert.assertNotNull(vm.state.value.current)
            Assert.assertTrue(vm.state.value.current!!.approximate)
            rule.waitUntil(6000) { rule.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("不足 1 km").assertExists()
        }
        move(29.342, 110.497, "张家界")
        screen("parkhome")
        rule.onNodeWithText("张家界").performScrollTo().performClick()
        rule.onNodeWithText("在地图上查看").performScrollTo().performClick()
        rule.onNodeWithText("张家界 · 退出查看").assertExists()
        screen("parkmap")
        rule.onNodeWithText("张家界 · 退出查看").performClick()
        Assert.assertNull(vm.state.value.park)
        rule.onNodeWithText("探索").performClick()
        move(39.737, 115.703, "房山")
        rule.onNodeWithText("张家界").assertDoesNotExist()
        rule.runOnIdle {
            system.setLocationEnabled(false)
            vm.refreshIfPermitted()
        }
        Assert.assertNull(vm.state.value.current)
        rule.onNodeWithText("打开定位设置").assertExists()
        rule.runOnIdle {
            system.setLocationEnabled(true)
            shadow.denyPermissions(access)
            vm.refreshIfPermitted()
        }
        Assert.assertNull(vm.state.value.current)
        rule.onNodeWithText("房山").assertDoesNotExist()
        rule.onNodeWithText("定位查找").assertExists()
    }

    @Test fun parkDirectoryAndConsent() {
        val app = rule.activity.application as GeoLensApplication
        val parks = runBlocking { com.example.geolens.data.location.ParkIndex.load(app) }
        Assert.assertEquals(241, parks.size)
        Assert.assertEquals("张家界", parks.minBy { it.distanceKm(Coordinates(29.34,110.5)) }.name)
        if (BuildConfig.LAB) return
        rule.waitUntil(8000) { rule.onAllNodesWithText("查找公园").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("定位查找").assertExists()
        rule.onNodeWithText("今日地质公园").assertDoesNotExist()
        rule.onNodeWithText("张家界").assertDoesNotExist()
        screen("fieldhome")
        rule.onNodeWithText("查找公园").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("张家界")
        rule.onNode(hasText("张家界") and !hasSetTextAction()).performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        fun waitFor(label: String) {
            try { rule.waitUntil(5500) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() } }
            catch (e: Throwable) { println(rule.onAllNodes(isRoot()).printToString()); throw e }
        }
        waitFor("三维地形")
        rule.onNodeWithText("三维地形").performScrollTo().performClick()
        waitFor("查询地形？")
        rule.onNodeWithText("取消").performClick()
        rule.onNodeWithText("关闭").performClick()
        rule.onNodeWithText("地图").performClick()
        screen("fieldmap")
        org.robolectric.shadows.ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
        rule.onNodeWithText("加载在线底图").performClick()
        waitFor("保留离线")
        if (BuildConfig.HAS_AMAP) {
            rule.onNodeWithText("同意并开启高德").assertExists()
            rule.onNodeWithText("高德地图开放平台隐私权政策").assertExists()
        }
        rule.onNodeWithText("保留离线").performClick()
        Assert.assertFalse(app.graph.preferences.amapEnabled())
        Assert.assertFalse(app.graph.preferences.onlineMap())
        app.graph.preferences.onlineMap(true)
        Assert.assertTrue(com.example.geolens.data.preferences.PreferencesStore(app).onlineMap())
        Assert.assertFalse(app.graph.preferences.amapEnabled())
        app.graph.preferences.onlineMap(true, amap = true)
        val saved = com.example.geolens.data.preferences.PreferencesStore(app)
        Assert.assertTrue(saved.amapEnabled())
        Assert.assertFalse(saved.onlineMap())
        app.graph.preferences.onlineMap(false)
        Assert.assertFalse(saved.amapEnabled())
        rule.onNodeWithText("镜头").performClick()
        rule.onNodeWithText("样例").assertDoesNotExist()
    }

    @Test fun amapRouteUsesUnmodifiedSearchCoordinatesAndEscapesNames() {
        val place = com.example.geolens.feature.map.Place("游客中心 & 入口",
            com.amap.api.maps.model.LatLng(29.342, 110.497), "")
        rule.runOnIdle { com.example.geolens.feature.map.goToPlace(rule.activity, place) }
        val route = org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivity.data!!
        Assert.assertEquals("amapuri", route.scheme)
        Assert.assertEquals("110.497", route.getQueryParameter("dlon"))
        Assert.assertEquals("29.342", route.getQueryParameter("dlat"))
        Assert.assertEquals("游客中心 & 入口", route.getQueryParameter("dname"))
        Assert.assertEquals("0", route.getQueryParameter("dev"))
        Assert.assertNull(route.getQueryParameter("slat"))
    }

    @Test fun photoToLocalTimelineArchiveAndShare() {
        val activity = rule.activity
        val graph = (activity.application as GeoLensApplication).graph
        val file = File(System.getProperty("geolens.root"), "specs/002-modern-naturalism/photography/field_bend.jpg")
        val id = runBlocking { (graph.draftImages.importFile(file) as Outcome.Success).value }
        rule.onNodeWithText("镜头").performClick()
        val lens = rule.runOnIdle { ViewModelProvider(activity)["lens", LensViewModel::class.java].also { it.imported(id) } }
        val dir = File(requireNotNull(System.getProperty("geolens.preview.dir"))).apply { mkdirs() }
        fun capture(name: String) {
            rule.waitForIdle()
            val view = activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width,view.height,android.graphics.Bitmap.Config.ARGB_8888)
            rule.runOnIdle { view.draw(android.graphics.Canvas(bitmap)) }
            File(dir, "screen-" + name + ".png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
        }
        rule.waitUntil(6000) { rule.onAllNodesWithContentDescription("本次观察的照片").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("开始识别").performScrollTo()
        rule.waitForIdle()
        Thread.sleep(150)
        capture("frame")
        rule.onNodeWithText("开始识别").performClick()
        rule.waitForIdle()
        rule.waitUntil(12000) { rule.onAllNodesWithText("观察手记").fetchSemanticsNodes().isNotEmpty() || lens.state.value.error != null }
        val state = lens.state.value
        Assert.assertNull(state.error)
        val result = state.session!!.analysis!!
        Assert.assertEquals(Source.LOCAL, result.source)
        Assert.assertEquals("河流峡谷", result.title)
        Assert.assertTrue(state.session!!.isComplete())
        Assert.assertNull(state.pending)
        Assert.assertEquals(Source.LOCAL, state.session!!.evolution!!.source)
        capture("local")
        val photo = BitmapFactory.decodeFile(state.previewFile!!.path)
        val poster = renderPoster(result, photo)
        // AndroidX FileProvider checks slash-delimited canonical paths. Exercise the
        // provider itself on Android in PosterShareTest, and the actual JPEG here.
        val exported = com.example.geolens.ui.posterFile(activity, poster)
        exported.copyTo(File(dir, "poster.jpg"), overwrite = true)
        Assert.assertEquals(1080, BitmapFactory.decodeFile(exported.path).width)
        Assert.assertNull(android.media.ExifInterface(exported.path).getAttribute("GPSLatitude"))
        val movie = File(dir, "river.gif")
        runBlocking { com.example.geolens.feature.timeline.renderMovie(state.session!!.evolution!!, movie) }
        javax.imageio.ImageIO.createImageInputStream(movie).use { input ->
            val reader = javax.imageio.ImageIO.getImageReadersByFormatName("gif").next()
            try {
                reader.input = input
                Assert.assertEquals(43, reader.getNumImages(true))
                repeat(43) { Assert.assertEquals(480, reader.read(it).width) }
            } finally { reader.dispose() }
        }
        val text = shareIntent(activity, result, null)
        Assert.assertEquals("text/plain", text.type)
        Assert.assertNull(text.clipData)
        rule.onNodeWithText("地球时光机").performScrollTo().performClick()
        rule.onNodeWithText("照片对照").performClick()
        rule.onNodeWithText("下一阶段").performScrollTo().performClick()
        rule.onNodeWithText("下一阶段").performScrollTo().performClick()
        rule.onNodeWithText("返回").performScrollTo()
        capture("split")
        rule.onNodeWithContentDescription("照片与剖面对照，左右滑动").performTouchInput { swipeRight() }
        rule.onNodeWithText("返回").performScrollTo().performClick()
        rule.onNodeWithText("保存到图鉴").performScrollTo().performClick()
        rule.onNodeWithText("确认保存").performClick()
        rule.waitUntil(8000) { rule.onAllNodesWithText("加入收藏").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("重看地球时光机 · 4 个阶段").performScrollTo().performClick()
        rule.onNodeWithText("本机 AI · 初步判断").assertExists()
        val transfer = com.example.geolens.data.discovery.NotebookTransfer(activity, graph.discoveries)
        runBlocking {
            val pass = "test-password-only".toCharArray()
            val out = java.io.ByteArrayOutputStream()
            Assert.assertEquals(1, transfer.export(out, pass))
            val bytes = out.toByteArray()
            Assert.assertEquals(0, transfer.restore(bytes.inputStream(), pass))
            val savedId = state.session!!.id
            Assert.assertTrue(graph.discoveries.delete(savedId) is Outcome.Success)
            Assert.assertEquals(1, transfer.restore(bytes.inputStream(), pass))
            val restored = (graph.discoveries.get(savedId) as Outcome.Success).value
            Assert.assertEquals(result, restored.analysis)
            Assert.assertEquals(state.session!!.evolution, restored.evolution)
            Assert.assertNotNull(graph.discoveries.mediaFile(restored.mediaId))
            Assert.assertNull(restored.location)
        }
    }
}

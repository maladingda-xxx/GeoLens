package com.example.geolens
import android.graphics.Bitmap
import android.graphics.Canvas

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35], shadows=[FileOps::class], qualifiers="zh-rCN-w390dp-h844dp-normal-port-xhdpi")
class PreviewTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(100)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        rule.runOnIdle { view.draw(Canvas(bitmap)) }
        File(File(requireNotNull(System.getProperty("geolens.preview.dir"))).apply { mkdirs() }, "$name.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private fun click(label:String, scroll:Boolean=false) {
        val node = rule.onNodeWithText(label)
        if (scroll) node.performScrollTo()
        node.performClick()
        rule.waitForIdle()
    }
    private fun waitText(label:String) {
        rule.waitUntil(8000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }
    @Test @Config(fontScale=1.6f, qualifiers="zh-rCN-w320dp-h680dp-normal-port-xhdpi")
    fun largeText() {
        waitText("完成任务")
        shot("screen-scaled")
        click("开始探索",true)
        shot("screen-bigfont")
        click("样例",true)
        click("地貌",true)
        waitText("查看演示")
        click("查看演示",true)
        waitText("保存到图鉴")
        click("保存到图鉴",true)
        click("返回观察")
        click("我的")
        click("设置")
        click("减少动态效果",true)
        click("图鉴")
        shot("screen-bigbook")
    }
    @Test fun invalidConnectionAndOfflineFallback() {
        click("我的")
        click("设置")
        click("使用在线服务", true)
        click("自建网关", true)
        rule.onAllNodes(hasSetTextAction())[1].performScrollTo().performTextInput("http://example.invalid/")
        click("保存连接", true)
        waitText("输入不符合要求，请检查后重试。")
        click("镜头")
        waitText("MOCK / 演示")
        click("图鉴")
        click("只看收藏")
        waitText("清除筛选")
        click("清除筛选", true)
        waitText("第一篇手记")
    }

    @Test fun mission() {
        click("探索任务",true)
        waitText("接受任务")
        click("接受任务",true)
        waitText("任务镜头")
        click("样例",true)
        click("岩石")
        waitText("查看演示")
        click("查看演示",true)
        waitText("保存到图鉴")
        click("保存到图鉴",true)
        click("确认保存")
        waitText("任务已完成，发现已记入图鉴")
        click("我的")
        click("探索足迹",true)
        waitText("已达成 0 项成就")
        click("返回")
        click("探索任务",true)
        waitText("已完成 · MOCK / 演示")
        click("已完成 · MOCK / 演示",true)
        waitText("撤回关联")
        click("撤回关联",true)
        waitText("进行中")
    }

    @Test fun screens() {
        waitText("完成任务")
        shot("screen-home")
        click("河谷", true)
        shot("screen-timeline")
        click("下一阶段", true)
        click("地图")
        shot("screen-map")
        click("图鉴")
        shot("screen-museum")
        click("我的")
        shot("screen-profile")
        click("设置")
        shot("screen-settings")
        click("返回")
        click("探索足迹", true)
        shot("screen-awards")
        click("我的")
        click("探索任务", true)
        waitText("接受任务")
        shot("screen-tasks")
        click("镜头")
        shot("screen-lens")
        click("样例", true)
        click("地貌")
        waitText("查看演示")
        shot("screen-confirm")
        click("查看演示",true)
        waitText("观察手记")
        shot("screen-report")
        click("地球时光机",true)
        click("下一阶段",true)
        click("返回",true)
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("如何观察？")
        click("提问",true)
        waitText("提问")
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("还要补拍什么？")
        click("提问",true)
        waitText("还要补拍什么？")
        waitText("提问")
        click("保存到图鉴",true)
        click("确认保存")
        waitText("加入收藏")
        shot("screen-detail")
        click("加入收藏",true)
        waitText("取消收藏")
        click("图鉴")
        waitText("MOCK / 演示")
        shot("screen-collection")
        rule.onNodeWithText("MOCK / 演示").performClick()
        waitText("观察问答")
        waitText("如何观察？")
        waitText("还要补拍什么？")
        click("重看地球时光机 · 4 个阶段", true)
        waitText("下一阶段")
        click("返回", true)
        waitText("删除发现")
        click("删除发现", true)
        click("保留")
        click("删除发现", true)
        click("确认删除")
        waitText("第一篇手记")
    }

    @Test @Config(qualifiers="zh-rCN-w320dp-h640dp-normal-port-night-xhdpi")
    fun compact() {
        waitText("完成任务")
        shot("screen-small")
        click("开始探索")
        shot("screen-darklens")
    }
}

// Robolectric on Windows reports a zero mode instead of ENOENT, and lacks rename/remove.
 // Only this host test maps those operations to real files in its temporary directory.
@Implements(android.system.Os::class)
class FileOps {
    companion object {
        @Implementation @JvmStatic fun lstat(path: String): android.system.StructStat {
            if (!File(path).exists()) throw android.system.ErrnoException("lstat", android.system.OsConstants.ENOENT)
            return android.system.Os.stat(path)
        }
        @Implementation @JvmStatic fun rename(from:String,to:String) {
            java.nio.file.Files.move(File(from).toPath(), File(to).toPath())
        }
        @Implementation @JvmStatic fun remove(path:String) {
            if (!File(path).delete()) throw android.system.ErrnoException("remove",android.system.OsConstants.ENOENT)
        }
    }
}

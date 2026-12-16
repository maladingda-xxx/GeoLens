package com.example.geolens

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], shadows = [FileOps::class], qualifiers = "zh-rCN-w320dp-h680dp-normal-port-xhdpi", fontScale = 1.3f)
class ConnectionTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun personalKeyEnablesOnlineAndSwitchingMethodClearsIt() {
        fun click(label: String) = rule.onNodeWithText(label).performScrollTo().performClick()
        rule.onNodeWithText("我的").performClick()
        click("设置")
        click("使用在线服务")
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("sk-ws-fixture.example_test")
        click("启用在线识别")
        rule.onNodeWithText("API Key 已启用。应用进程结束后需重新输入。").assertExists()
        rule.onNodeWithText("镜头").performClick()
        rule.onNodeWithText("在线 / 观察建议").assertExists()
        rule.onNodeWithContentDescription("关闭镜头").performClick()
        click("设置")
        click("自建网关")
        click("使用个人 API Key")
        rule.onNodeWithText("启用在线识别").assertIsNotEnabled()
        rule.onNodeWithText("镜头").performClick()
        rule.onNodeWithText("本机 AI · 初步判断").assertExists()
    }

    @Test fun credentialsBoundToSavedReceiverAndSampleStaysOffline() {
        fun click(label: String) = rule.onNodeWithText(label).performScrollTo().performClick()
        rule.onNodeWithText("我的").performClick()
        click("设置")
        click("使用在线服务")
        click("自建网关")
        rule.onNodeWithText("检查连接").assertDoesNotExist()
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[1].performScrollTo().performTextInput("https://127.0.0.1:8443/")
        click("保存连接")
        inputs[2].performScrollTo().performTextInput("temporary")
        rule.onNodeWithText("检查连接").assertIsNotEnabled()
        click("使用临时凭据")
        rule.onNodeWithText("检查连接").assertIsEnabled()
        inputs[1].performScrollTo().performTextReplacement("https://example.invalid/")
        rule.onNodeWithText("检查连接").assertDoesNotExist()
        rule.onNodeWithText("镜头").performClick()
        rule.onNodeWithText("在线 / 观察建议").assertExists()
        click("样例")
        click("地貌")
        rule.waitUntil(8000) { rule.onAllNodesWithText("查看演示").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("MOCK / 演示").assertExists()
    }
}

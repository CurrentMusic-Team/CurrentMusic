package com.rcst20.currentmusic.engine

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EngineActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesInNativeSearchAndCanOpenAccount() {
        compose.onNodeWithTag("search-input").assertIsDisplayed()
        compose.onNodeWithText("网易云音乐").assertIsDisplayed()
        compose.onNodeWithText("酷狗概念版").assertIsDisplayed()
        compose.onNodeWithText("QQ 音乐").assertIsDisplayed()
        compose.onNodeWithText("哔哩哔哩").assertIsDisplayed()
        compose.onNodeWithText("登录 / 注册").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("密码登录"))
            .fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("密码登录").assertIsDisplayed()
        compose.onNodeWithText("邮箱验证码登录").assertIsDisplayed()
        compose.onNodeWithText("返回搜索").performClick()
        compose.onNodeWithTag("search-input").assertIsDisplayed()
    }
}

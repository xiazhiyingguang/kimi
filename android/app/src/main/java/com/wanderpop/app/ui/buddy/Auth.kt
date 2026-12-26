package com.wanderpop.app.ui.buddy

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun AuthScreen(s: Studio) {
    var registering by rememberSaveable { mutableStateOf(false) }
    var account by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var nickname by rememberSaveable { mutableStateOf("") }
    var petName by rememberSaveable { mutableStateOf("青团") }

    Column(
        Modifier.fillMaxSize()
            .background(Milk)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Mascot(Modifier.size(168.dp), s.authBusy) {}
        Label("WanderPop · 漫游搭子", 26, bold = true)
        Label(
            if (registering) "创建专属云端账号，多端同步你的行程、照片与聊天"
            else "登录后同步你的云端好友、旅行日记与宠物记忆",
            14,
            Gray,
        )

        Row(
            Modifier.fillMaxWidth().background(Fog, CircleShape).padding(4.dp)
        ) {
            listOf("登录账号", "注册新账号").forEachIndexed { idx, title ->
                val active = registering == (idx == 1)
                Box(
                    Modifier.weight(1f)
                        .clip(CircleShape)
                        .background(if (active) Color.White else Color.Transparent)
                        .clickable {
                            registering = idx == 1
                            s.clearAuthError()
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Label(title, 14, if (active) Ink else Gray, true)
                }
            }
        }

        Panel {
            Field(
                if (registering) "用户名（字母/数字）或邮箱" else "用户名或邮箱",
                account,
            ) { account = it }
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("密码（至少 6 位）") },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
            )
            if (registering) {
                Field("你的昵称", nickname) { nickname = it }
                Field("宠物分身名字", petName) { petName = it.take(10) }
            }
            if (s.authError.isNotBlank()) {
                Label(s.authError, 13, Red, true)
            }
            Action(
                if (s.authBusy) "请稍候…" else if (registering) "注册并进入" else "登录",
                Modifier.fillMaxWidth(),
                Ink,
            ) {
                if (s.authBusy) return@Action
                if (registering) {
                    s.registerAccount(account, password, nickname, petName)
                } else {
                    s.loginAccount(account, password)
                }
            }
        }

        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Label("或者直接体验已灌入 16 位旅友和 32 条真实消息的云端账号", 12, Gray)
            Action(
                if (s.authBusy) "连接中…" else "一键登录演示账号（bear）",
                Modifier.fillMaxWidth(),
                Lime,
            ) {
                if (!s.authBusy) s.loginDemoAccount()
            }
        }
    }
}

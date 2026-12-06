package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 登录 / 注册。
 *
 * 只有 QQ 邮箱能注册（服务端也这么卡），所以输入框下面直接写清楚，
 * 免得用户拿 Gmail 试三次才发现。
 */
@Composable
fun AuthScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onDone: () -> Unit
) {
    var register by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var invite by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var countdown by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        }
    }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ScreenHeader(
                title = if (register) "注册" else "登录",
                subtitle = "境 · 云端",
                onBack = onBack
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(8.dp))
                Text(
                    if (register) "云端会存下你的角色、对话与设置。" else "登录后可以换设备接着写。",
                    style = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Ink.TextDim, lineHeight = 26.sp)
                )
                Spacer(Modifier.height(22.dp))

                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp)) {
                        Field("QQ 邮箱", email, { email = it.trim() }, "153999885@qq.com", KeyboardType.Email)
                        Spacer(Modifier.height(14.dp))
                        Field("密码", password, { password = it }, "至少 8 位", KeyboardType.Password, masked = true)

                        if (register) {
                            Spacer(Modifier.height(14.dp))
                            Row(verticalAlignment = Alignment.Bottom) {
                                Box(Modifier.weight(1f)) {
                                    Field("邮箱验证码", code, { code = it.trim().take(6) }, "6 位数字", KeyboardType.Number)
                                }
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    Modifier
                                        .heightIn(min = 50.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (countdown == 0 && email.isNotBlank()) Ink.SurfaceMax else Ink.SurfaceHi)
                                        .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
                                        .clickable(enabled = countdown == 0 && email.isNotBlank() && !busy) {
                                            busy = true
                                            error = null
                                            vm.sendCode(email) { r ->
                                                busy = false
                                                r.onSuccess {
                                                    countdown = 60
                                                    info = "验证码已发到邮箱，10 分钟内有效"
                                                }
                                                r.onFailure { error = it.message }
                                            }
                                        }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (countdown > 0) "${countdown}s" else "发送",
                                        style = TextStyle(
                                            fontFamily = Body,
                                            fontSize = 13.sp,
                                            color = if (countdown == 0 && email.isNotBlank()) Ink.Gold else Ink.TextFaint
                                        )
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Field("邀请码", invite, { invite = it.trim().uppercase() }, "8 位，向管理员要", KeyboardType.Text)
                        }
                    }
                }

                if (error != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        error!!,
                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Rose, lineHeight = 18.sp)
                    )
                }
                if (info != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        info!!,
                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Sage, lineHeight = 18.sp)
                    )
                }

                Spacer(Modifier.height(20.dp))
                PrimaryButton(
                    text = if (busy) "请稍候…" else if (register) "注册并登录" else "登录",
                    enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                ) {
                    busy = true
                    error = null
                    info = null
                    if (register) {
                        vm.register(email, code, password, invite) { r ->
                            busy = false
                            r.onSuccess { onDone() }
                            r.onFailure { error = it.message }
                        }
                    } else {
                        vm.login(email, password) { r ->
                            busy = false
                            r.onSuccess { onDone() }
                            r.onFailure { error = it.message }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { register = !register; error = null; info = null }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (register) "已经有账号，去登录" else "没有账号，用邀请码注册",
                        style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Gold)
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "仅支持 @qq.com / @foxmail.com",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                        modifier = Modifier.padding(bottom = 24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    keyboard: KeyboardType,
    masked: Boolean = false
) {
    Column {
        Label(label)
        Spacer(Modifier.height(7.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(placeholder, style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.TextFaint))
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Text),
                cursorBrush = SolidColor(Ink.Gold),
                visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboard),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

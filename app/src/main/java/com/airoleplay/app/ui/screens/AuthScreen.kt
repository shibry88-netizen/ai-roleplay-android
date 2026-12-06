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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.airoleplay.app.ui.components.HLine
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import kotlinx.coroutines.delay

/**
 * 账号：登录 / 注册两个标签。
 *
 * 注册分两步：先发确认信到 QQ 邮箱，点开邮件里的链接（或在下面输 6 位码）确认这个邮箱是本人的，
 * 再设密码完成注册。没确认过的邮箱服务端直接拒，绕不过去。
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
    var invite by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    // 注册第二步的状态
    var mailed by remember { mutableStateOf(false) }
    var ticket by remember { mutableStateOf("") }
    var verified by remember { mutableStateOf(false) }

    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var countdown by remember { mutableStateOf(0) }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        }
    }

    // 用户去邮件里点了链接的话，这里 3 秒内就能看到
    LaunchedEffect(mailed, ticket, verified) {
        if (mailed && ticket.isNotBlank() && !verified) {
            while (true) {
                delay(3000)
                if (vm.verifyStatus(ticket).getOrNull() == true) {
                    verified = true
                    break
                }
            }
        }
    }

    fun resetMessages() {
        error = null
        info = null
    }

    fun sendMail() {
        busy = true
        resetMessages()
        vm.startVerify(email) { r ->
            busy = false
            r.onSuccess {
                ticket = it.ticket
                mailed = true
                verified = false
                countdown = 60
                info = "确认信已发到 $email，15 分钟内有效"
            }
            r.onFailure { error = it.message }
        }
    }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ScreenHeader(title = "账号", subtitle = "境 · 云端", onBack = onBack)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(6.dp))
                AuthTabs(if (register) 1 else 0) { i ->
                    if ((i == 1) != register) {
                        register = i == 1
                        mailed = false
                        verified = false
                        code = ""
                        resetMessages()
                    }
                }
                Spacer(Modifier.height(18.dp))

                Text(
                    when {
                        !register -> "登录后可以换设备接着写。"
                        !mailed -> "先用 QQ 邮箱确认一下，再设密码。"
                        verified -> "邮箱已确认，设个密码就完成了。"
                        else -> "去邮箱点一下确认链接，或者把 6 位码填在下面。"
                    },
                    style = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Ink.TextDim, lineHeight = 26.sp)
                )
                Spacer(Modifier.height(18.dp))

                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp)) {
                        Field("QQ 邮箱", email, { email = it.trim().lowercase() }, "请输入 QQ 邮箱", KeyboardType.Email)

                        if (!register) {
                            Spacer(Modifier.height(14.dp))
                            Field("密码", password, { password = it }, "输入密码", KeyboardType.Password, masked = true)
                        } else {
                            if (!mailed) {
                                Spacer(Modifier.height(14.dp))
                                Field("邀请码", invite, { invite = it.trim().uppercase() }, "8 位，向管理员要", KeyboardType.Text)
                            } else {
                                if (!verified) {
                                    Spacer(Modifier.height(14.dp))
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Box(Modifier.weight(1f)) {
                                            Field(
                                                "邮件里的 6 位码",
                                                code,
                                                { code = it.trim().take(6) },
                                                "6 位数字",
                                                KeyboardType.Number
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        SmallButton(
                                            text = if (busy) "…" else "确认",
                                            enabled = !busy && code.length == 6
                                        ) {
                                            busy = true
                                            resetMessages()
                                            vm.confirmVerify(email, code) { r ->
                                                busy = false
                                                r.onSuccess {
                                                    verified = true
                                                    info = "邮箱已确认，接着设密码"
                                                }
                                                r.onFailure { error = it.message }
                                            }
                                        }
                                    }
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("✓", style = TextStyle(fontSize = 13.sp, color = Ink.Sage))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "$email 已确认",
                                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Sage),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            "换一个",
                                            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint),
                                            modifier = Modifier
                                                .clickable {
                                                    mailed = false
                                                    verified = false
                                                    code = ""
                                                    resetMessages()
                                                }
                                                .padding(6.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                HLine()
                                Spacer(Modifier.height(14.dp))
                                Field("设置密码", password, { password = it }, "至少 8 位", KeyboardType.Password, masked = true)
                            }
                        }
                    }
                }

                if (register && !mailed) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "确认信会发到你的 QQ 邮箱。点开里面的按钮，或者把 6 位码填回来，才算确认这个邮箱是你的。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint, lineHeight = 18.sp)
                    )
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

                when {
                    !register -> PrimaryButton(
                        text = if (busy) "请稍候…" else "登录",
                        enabled = !busy && email.isNotBlank() && password.isNotBlank()
                    ) {
                        busy = true
                        resetMessages()
                        vm.login(email, password) { r ->
                            busy = false
                            r.onSuccess { onDone() }
                            r.onFailure { error = it.message }
                        }
                    }

                    !mailed -> PrimaryButton(
                        text = if (busy) "发送中…" else "发送确认邮件",
                        enabled = !busy && email.isNotBlank()
                    ) { sendMail() }

                    else -> {
                        PrimaryButton(
                            text = if (busy) "请稍候…" else "完成注册",
                            enabled = !busy && verified && password.length >= 8
                        ) {
                            busy = true
                            resetMessages()
                            vm.register(email, password, invite) { r ->
                                busy = false
                                r.onSuccess { onDone() }
                                r.onFailure { error = it.message }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                if (countdown > 0) "${countdown}s 后可重新发送" else "没收到？重新发送确认邮件",
                                style = TextStyle(
                                    fontFamily = Body,
                                    fontSize = 12.sp,
                                    color = if (countdown > 0) Ink.TextFaint else Ink.Gold
                                ),
                                modifier = Modifier
                                    .clickable(enabled = countdown == 0 && !busy) { sendMail() }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                if (!register) {
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        Text(
                            "还没有账号？上面切到「注册」",
                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "仅支持 @qq.com / @foxmail.com / @vip.qq.com",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                        modifier = Modifier.padding(bottom = 24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthTabs(current: Int, onChange: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(Ink.SurfaceHi)
            .border(1.dp, Ink.LineSoft, RoundedCornerShape(15.dp))
            .padding(4.dp)
    ) {
        listOf("登录", "注册").forEachIndexed { i, name ->
            val on = i == current
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) Ink.Gold.copy(alpha = 0.15f) else Color.Transparent)
                    .clickable { onChange(i) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    name,
                    style = TextStyle(
                        fontFamily = Body,
                        fontSize = 13.5.sp,
                        color = if (on) Ink.Gold else Ink.TextDim,
                        fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                        letterSpacing = 1.sp
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SmallButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) Ink.Gold else Ink.SurfaceMax)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 13.sp,
                color = if (enabled) Ink.OnGold else Ink.TextFaint,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 1
        )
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
                Text(
                    placeholder,
                    style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.TextFaint),
                    maxLines = 1
                )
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

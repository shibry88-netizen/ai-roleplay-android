package com.airoleplay.app.ui.theme

import androidx.compose.ui.unit.dp

/**
 * 全应用统一的空间与尺寸标尺（4dp 基准网格）。
 * 所有新重构页面与组件优先引用这里，避免散落的魔法数字。
 */
object JingSpace {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val section = 28.dp
}

object JingSize {
    val iconBtn = 40.dp
    val iconBtnCompact = 36.dp
    val avatarSm = 30
    val avatarMd = 46
    val avatarLg = 60
    val chevronBadge = 26.dp
}

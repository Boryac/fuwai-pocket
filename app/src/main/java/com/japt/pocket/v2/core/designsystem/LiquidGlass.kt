package com.japt.pocket.v2.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** 全局界面风格状态（统一由官方 Glasmio 0.1.7 + Apple 极简体系承载）。 */
val LocalVisualStyle = staticCompositionLocalOf { VisualStyle.LIQUID_GLASS }

/** 液态玻璃材质档位：标准 Regular / 清透 Clear（供官方 Glasmio 底栏与胶囊按钮读取）。 */
val LocalGlassMaterialMode = staticCompositionLocalOf { GlassMaterialMode.REGULAR }

/** 判断当前是否启用液态玻璃模式。 */
val isLiquidGlass: Boolean
    @Composable get() = LocalVisualStyle.current == VisualStyle.LIQUID_GLASS

/** 页面级 Scaffold 容器底色：纯平 Apple 灰 #F5F5F7 / 深色 #000000，零渐变零离屏开销。 */
@Composable
fun appScaffoldContainerColor(): Color = MaterialTheme.colorScheme.background

/**
 * 顶栏容器色：液态玻璃模式下交由 [Modifier.liquidGlassTopBar] 绘制轻量半透明底色与发丝边；
 * 开启降低透明度（reduceTransparency）或非玻璃模式时回退至纯实底画布色。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun appTopBarColors(): TopAppBarColors {
    val solid = appScaffoldContainerColor()
    val container = if (isLiquidGlass && !LocalReduceTransparency.current) Color.Transparent else solid
    return TopAppBarDefaults.topAppBarColors(
        containerColor = container,
        scrolledContainerColor = container,
    )
}

/**
 * 轻量液态玻璃顶栏修饰符：
 * - 玻璃模式下叠加微透光浅/深色底 + 0.5dp 顶部高光发丝线 + 0.5dp 底部发丝分隔线（无离屏全屏模糊开销）；
 * - `reduceTransparency` 或非玻璃模式下回退为纯实底背景与克制底部分隔线。
 */
@Composable
fun Modifier.liquidGlassTopBar(): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val glassActive = isLiquidGlass && !LocalReduceTransparency.current

    val tintColor = when {
        !glassActive -> scheme.background
        dark -> Color(0xCC121214)
        else -> Color(0xD9F5F5F7)
    }
    val topSpecular = when {
        !glassActive -> Color.Transparent
        dark -> Color.White.copy(alpha = 0.06f)
        else -> Color.White.copy(alpha = 0.55f)
    }
    val bottomHairline = if (dark) {
        Color.White.copy(alpha = 0.12f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }

    return this
        .background(tintColor)
        .drawWithContent {
            drawContent()
            val strokePx = 0.5.dp.toPx()
            val halfStroke = strokePx / 2f
            if (glassActive) {
                drawLine(
                    color = topSpecular,
                    start = Offset(0f, halfStroke),
                    end = Offset(size.width, halfStroke),
                    strokeWidth = strokePx,
                )
            }
            drawLine(
                color = bottomHairline,
                start = Offset(0f, size.height - halfStroke),
                end = Offset(size.width, size.height - halfStroke),
                strokeWidth = strokePx,
            )
        }
}

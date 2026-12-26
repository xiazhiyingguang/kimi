package com.wanderpop.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * WanderPop 统一极简线性双色图标体系（全 App 统一 1.9dp 圆润线条 + 选中态柔色填充）
 * 告别杂乱粗重的默认图标，保持小红书/Airbnb 级别的视觉一致性。
 */
object WanderIcons {

    @Composable
    fun Explore(
        tint: Color,
        filled: Boolean = false,
        size: Dp = 22.dp,
        modifier: Modifier = Modifier
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.082f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val center = Offset(s / 2f, s / 2f)
            val r = s * 0.39f

            if (filled) {
                drawCircle(color = tint.copy(alpha = 0.16f), radius = r, center = center)
            }
            drawCircle(color = tint, radius = r, center = center, style = stroke)

            // 精致指南针菱形指针
            val diamond = Path().apply {
                moveTo(s * 0.65f, s * 0.35f)
                lineTo(s * 0.56f, s * 0.56f)
                lineTo(s * 0.35f, s * 0.65f)
                lineTo(s * 0.44f, s * 0.44f)
                close()
            }
            if (filled) {
                drawPath(diamond, color = tint)
            } else {
                drawPath(diamond, color = tint, style = stroke)
            }
        }
    }

    @Composable
    fun Trip(
        tint: Color,
        filled: Boolean = false,
        size: Dp = 22.dp,
        modifier: Modifier = Modifier
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.082f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val bodyLeft = s * 0.16f
            val bodyTop = s * 0.30f
            val bodyW = s * 0.68f
            val bodyH = s * 0.54f
            val cr = CornerRadius(s * 0.14f, s * 0.14f)

            if (filled) {
                drawRoundRect(tint.copy(alpha = 0.18f), Offset(bodyLeft, bodyTop), Size(bodyW, bodyH), cr)
            }
            drawRoundRect(tint, Offset(bodyLeft, bodyTop), Size(bodyW, bodyH), cr, style = stroke)

            // 手提把
            val handle = Path().apply {
                moveTo(s * 0.37f, bodyTop)
                lineTo(s * 0.37f, s * 0.19f)
                quadraticTo(s * 0.37f, s * 0.14f, s * 0.43f, s * 0.14f)
                lineTo(s * 0.57f, s * 0.14f)
                quadraticTo(s * 0.63f, s * 0.14f, s * 0.63f, s * 0.19f)
                lineTo(s * 0.63f, bodyTop)
            }
            drawPath(handle, color = tint, style = stroke)

            // 精致中线绑带
            drawLine(tint, Offset(s * 0.35f, bodyTop + s * 0.15f), Offset(s * 0.35f, bodyTop + bodyH - s * 0.15f), strokeWidth = s * 0.072f, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.65f, bodyTop + s * 0.15f), Offset(s * 0.65f, bodyTop + bodyH - s * 0.15f), strokeWidth = s * 0.072f, cap = StrokeCap.Round)
        }
    }

    @Composable
    fun Social(
        tint: Color,
        filled: Boolean = false,
        size: Dp = 23.dp,
        modifier: Modifier = Modifier
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.082f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val bubble = Path().apply {
                moveTo(s * 0.24f, s * 0.74f)
                quadraticTo(s * 0.13f, s * 0.64f, s * 0.13f, s * 0.48f)
                quadraticTo(s * 0.13f, s * 0.20f, s * 0.50f, s * 0.20f)
                quadraticTo(s * 0.87f, s * 0.20f, s * 0.87f, s * 0.48f)
                quadraticTo(s * 0.87f, s * 0.76f, s * 0.50f, s * 0.76f)
                lineTo(s * 0.34f, s * 0.76f)
                lineTo(s * 0.18f, s * 0.86f)
                close()
            }
            if (filled) {
                drawPath(bubble, color = tint.copy(alpha = 0.18f))
            }
            drawPath(bubble, color = tint, style = stroke)
            // 气泡内两个轻盈对话圆点（小红书/微信统一精致感）
            drawCircle(tint, radius = s * 0.048f, center = Offset(s * 0.40f, s * 0.48f))
            drawCircle(tint, radius = s * 0.048f, center = Offset(s * 0.60f, s * 0.48f))
        }
    }

    @Composable
    fun SparkAi(
        tint: Color,
        filled: Boolean = false,
        size: Dp = 22.dp,
        modifier: Modifier = Modifier
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.080f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val star = Path().apply {
                moveTo(s * 0.46f, s * 0.14f)
                quadraticTo(s * 0.48f, s * 0.45f, s * 0.78f, s * 0.48f)
                quadraticTo(s * 0.48f, s * 0.51f, s * 0.46f, s * 0.82f)
                quadraticTo(s * 0.44f, s * 0.51f, s * 0.14f, s * 0.48f)
                quadraticTo(s * 0.44f, s * 0.45f, s * 0.46f, s * 0.14f)
                close()
            }
            if (filled) {
                drawPath(star, color = tint.copy(alpha = 0.22f))
            }
            drawPath(star, color = tint, style = stroke)
            // 右上角精致小星点
            drawCircle(tint, radius = s * 0.055f, center = Offset(s * 0.78f, s * 0.22f))
        }
    }

    @Composable
    fun Profile(
        tint: Color,
        filled: Boolean = false,
        size: Dp = 22.dp,
        modifier: Modifier = Modifier
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.082f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            if (filled) {
                drawCircle(tint.copy(alpha = 0.18f), radius = s * 0.16f, center = Offset(s * 0.50f, s * 0.32f))
            }
            drawCircle(tint, radius = s * 0.16f, center = Offset(s * 0.50f, s * 0.32f), style = stroke)
            val shoulders = Path().apply {
                moveTo(s * 0.20f, s * 0.82f)
                quadraticTo(s * 0.22f, s * 0.58f, s * 0.50f, s * 0.58f)
                quadraticTo(s * 0.78f, s * 0.58f, s * 0.80f, s * 0.82f)
            }
            if (filled) {
                val filledBody = Path().apply {
                    addPath(shoulders)
                    close()
                }
                drawPath(filledBody, color = tint.copy(alpha = 0.16f))
            }
            drawPath(shoulders, color = tint, style = stroke)
        }
    }

    /**
     * 小红书风格精致线性爱心（未点赞为干净 1.8dp 描边，点赞后珊瑚红实心填充）
     */
    @Composable
    fun Heart(
        tint: Color,
        filled: Boolean,
        size: Dp = 22.dp,
        modifier: Modifier = Modifier
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val heart = Path().apply {
                moveTo(s * 0.50f, s * 0.84f)
                cubicTo(s * 0.15f, s * 0.62f, s * 0.10f, s * 0.35f, s * 0.26f, s * 0.23f)
                cubicTo(s * 0.36f, s * 0.16f, s * 0.46f, s * 0.22f, s * 0.50f, s * 0.31f)
                cubicTo(s * 0.54f, s * 0.22f, s * 0.64f, s * 0.16f, s * 0.74f, s * 0.23f)
                cubicTo(s * 0.90f, s * 0.35f, s * 0.85f, s * 0.62f, s * 0.50f, s * 0.84f)
                close()
            }
            if (filled) drawPath(heart, color = tint)
            else drawPath(heart, color = tint, style = stroke)
        }
    }

    /**
     * 小红书风格精致五角星收藏图标
     */
    @Composable
    fun Star(
        tint: Color,
        filled: Boolean,
        size: Dp = 22.dp,
        modifier: Modifier = Modifier
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val cx = s / 2f
            val cy = s * 0.52f
            val outerR = s * 0.40f
            val innerR = s * 0.185f
            val path = Path()
            for (i in 0 until 10) {
                val angle = (-90.0 + i * 36.0) * PI / 180.0
                val r = if (i % 2 == 0) outerR else innerR
                val x = cx + (r * cos(angle)).toFloat()
                val y = cy + (r * sin(angle)).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            if (filled) drawPath(path, color = tint)
            else drawPath(path, color = tint, style = stroke)
        }
    }

    /**
     * 小红书风格双点评论气泡图标
     */
    @Composable
    fun Comment(
        tint: Color,
        size: Dp = 22.dp,
        modifier: Modifier = Modifier
    ) {
        Social(tint = tint, filled = false, size = size, modifier = modifier)
    }

    /**
     * WanderPop 原创旅行 AI 纸飞机/罗盘徽章（温暖珊瑚橙渐变 + 折纸航线，彻底原创不模仿其他 AI 产品）
     */
    @Composable
    fun WanderAiEmblem(modifier: Modifier = Modifier) {
        Canvas(modifier = modifier) {
            val s = size.minDimension
            val r = s / 2f
            // 柔和暖珊瑚-杏金渐变圆徽章
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFFF7A6B), Color(0xFFFFA85C)),
                    start = Offset(0f, 0f),
                    end = Offset(s, s)
                ),
                radius = r
            )
            // 内环极细光圈
            drawCircle(
                color = Color.White.copy(alpha = 0.25f),
                radius = r * 0.84f,
                style = Stroke(width = s * 0.025f)
            )
            // 极简纸飞机剪影（寓意自由出发）
            val plane = Path().apply {
                moveTo(s * 0.72f, s * 0.29f)
                lineTo(s * 0.25f, s * 0.48f)
                lineTo(s * 0.46f, s * 0.55f)
                lineTo(s * 0.54f, s * 0.75f)
                close()
            }
            drawPath(plane, color = Color.White)
            // 折痕细线
            drawLine(
                color = Color(0xFFFF7A6B).copy(alpha = 0.7f),
                start = Offset(s * 0.70f, s * 0.31f),
                end = Offset(s * 0.46f, s * 0.55f),
                strokeWidth = s * 0.032f,
                cap = StrokeCap.Round
            )
        }
    }
}

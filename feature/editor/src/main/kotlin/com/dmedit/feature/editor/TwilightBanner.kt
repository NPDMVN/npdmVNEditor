package com.dmedit.feature.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

private val scene by lazy { landscape().asImageBitmap() }

/** Static, low-resolution artwork. Keep the moon and towers anchored to the right edge. */
@Composable
internal fun TwilightBanner(modifier: Modifier = Modifier) {
    Spacer(modifier.drawWithCache {
        val height = minOf(size.height, size.width * 0.46f)
        val width = (height * scene.width / scene.height).roundToInt()
        val night = Color(0xFF1D2356)
        val left = Brush.horizontalGradient(
            0f to night, 0.25f to night.copy(alpha = .97f), .47f to night.copy(alpha = .72f),
            .64f to Color.Transparent, startX = maxOf(0f, size.width - width * .88f), endX = size.width
        )
        val top = if (height < size.height)
            Brush.verticalGradient(listOf(night, Color.Transparent), size.height - height, size.height - height * .7f)
        else null
        val offset = IntOffset(size.width.roundToInt() - width, size.height.roundToInt() - height.roundToInt())
        val imageSize = IntSize(width, height.roundToInt())
        onDrawBehind {
            drawRect(night)
            drawImage(scene, dstOffset = offset, dstSize = imageSize, filterQuality = FilterQuality.None)
            drawRect(left)
            if (top != null) drawRect(top, topLeft = Offset.Zero)
        }
    })
}

private fun landscape(): Bitmap {
    val image = Bitmap.createBitmap(270, 84, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val paint = Paint().apply { isAntiAlias = false }
    val random = Random(140)
    fun block(x: Int, y: Int, w: Int, h: Int, rgb: Int) {
        paint.color = rgb or 0xff000000.toInt()
        canvas.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), paint)
    }
    fun disk(x: Int, y: Int, radius: Int, color: Int) {
        for (d in -radius..radius) {
            val r = sqrt((radius * radius - d * d).toDouble()).roundToInt()
            block(x - r, y + d, r * 2 + 1, 1, color)
        }
    }
    val sky = listOf(0x292661,0x373380,0x46419E,0x514CB3,0x6056CB,0x7365DC,0x8D77E5,
        0xB08AEE,0xDB9DE6,0xFFB2D0,0xFFCEAB,0xFFE2AC)
    sky.forEachIndexed { i, c -> block(0, i * 5, 270, 5, c) }
    repeat(95) {
        val x = random.nextInt(95,270)
        val y = random.nextInt(1,37)
        block(x, y, 1, 1, if (it % 2 == 0) 0xE8E5FF else 0x9487E4)
    }
    for ((x,y) in listOf(154 to 15, 180 to 8, 169 to 28, 256 to 12, 218 to 8, 206 to 31)) {
        block(x - 1, y, 3, 1, 0xCFC6FF)
        block(x, y - 2, 1, 5, 0xFFF9DB)
    }
    disk(198, 21, 13, 0x8377E0)
    disk(198, 21, 11, 0xD6B6E8)
    disk(198, 21, 10, 0xFFF2CC)
    disk(195, 16, 2, 0xFFE1B6)
    disk(203, 24, 2, 0xFFE1B6)
    block(196, 17, 2, 2, 0xFFE1B6)
    fun cloud(x: Int, y: Int, w: Int, color: Int) {
        block(x, y, w, 1, color)
        block(x + w / 4, y - 2, w / 2, 2, color)
        block(x + w / 3, y - 3, w / 4, 1, color)
        block(x - 5, y + 2, w / 3, 1, color)
    }
    cloud(172,30,26,0xAC93ED)
    cloud(202,34,29,0xD3A3F5)
    cloud(246,24,28,0x8D80ED)
    cloud(136,39,42,0xCC9DEC)
    fun ridge(points: List<Pair<Int,Int>>, color: Int, light: Int) {
        points.zipWithNext().forEach { (a,b) ->
            for (x in a.first until b.first step 2) {
                val y = a.second + (x - a.first) * (b.second - a.second) / (b.first - a.first)
                block(x,y,2,84-y,color)
                if (b.second < a.second) block(x,y,2,random.nextInt(1,5),light)
            }
        }
    }
    ridge(listOf(0 to 53,136 to 48,162 to 35,182 to 53,202 to 38,226 to 54,260 to 30,270 to 43),
        0x8270CC,0xAF90E7)
    ridge(listOf(0 to 53,150 to 41,184 to 60,228 to 47,250 to 53,270 to 41),0x4B4EAB,0x7267CC)
    // Stone bridge and arched openings.
    block(150,55,87,3,0x353576)
    for (x in 150..230 step 10) {
        block(x,58,3,22,0x353576)
        block(x-2,58,7,2,0x353576)
    }
    block(211,41,34,20,0x272857)
    for (x in 211..245 step 4) block(x,39,2,2,0x272857)
    fun tower(x: Int, y: Int, w: Int) {
        block(x-w,y,w*2+1,56-y,0x272656)
        block(x-w,y,2,56-y,0x645AB1)
        block(x-w-1,y,w*2+3,2,0x191F4F)
        for (i in 0..w+1) {
            block(x-i,y-2*(w+2-i),2*i+1,2,0x242050)
            block(x-i,y-2*(w+2-i),i,2,0x473D92)
        }
        block(x,y-2*w-9,1,6,0x1F2350)
        block(x+1,y-2*w-8,4,3,0xFA6673)
        block(x+5,y-2*w-7,3,2,0xFA6673)
        for (row in y+4..49 step 8) {
            block(x-2,row,2,3,0xFFBD70)
            block(x+2,row,1,3,0xFFE09C)
        }
    }
    tower(227,27,5)
    tower(216,35,3)
    tower(238,32,3)
    block(224,46,7,10,0x171D43)
    block(225,44,5,3,0x171D43)
    block(226,47,3,8,0xFF9B59)
    block(226,49,2,6,0xFFDB87)
    ridge(listOf(0 to 62,145 to 50,182 to 72,200 to 66,214 to 54,244 to 54,270 to 47),0x242856,0x3F437F)
    fun pine(x: Int, y: Int, h: Int, color: Int) {
        block(x-1,y-h,2,h,color)
        for (i in 1..h*4/5) {
            val w = i/5 + (i%5)/2
            block(x-w,y-h+i,w*2+1,1,color)
        }
    }
    repeat(29) { pine(random.nextInt(130,270),random.nextInt(71,86),random.nextInt(9,21),0x1B234C) }
    ridge(listOf(0 to 64,154 to 60,186 to 81,222 to 72,270 to 60),0x121A3E,0x222657)
    pine(258,76,39,0x121A3E)
    pine(249,73,24,0x121A3E)
    pine(151,72,35,0x141B44)
    repeat(16) { block(random.nextInt(142,269), random.nextInt(62,81),1,1,0xFFCC7A) }
    return image
}

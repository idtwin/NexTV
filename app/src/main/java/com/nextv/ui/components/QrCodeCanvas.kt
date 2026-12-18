package com.nextv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nextv.core.pairing.QrCodeMatrix
import kotlin.math.ceil

@Composable
fun QrCodeCanvas(
    content: String,
    modifier: Modifier = Modifier,
) {
    val matrix = remember(content) {
        if (content.isBlank()) emptyList() else QrCodeMatrix.encode(content)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(12.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val rows = matrix.size
            if (rows == 0) return@Canvas
            val cols = matrix.first().size
            if (cols == 0) return@Canvas

            val cellWidth = size.width / cols
            val cellHeight = size.height / rows
            // Slight overlap prevents subpixel hairlines when scaling on TV screens.
            val moduleW = ceil(cellWidth.toDouble()).toFloat().coerceAtLeast(cellWidth)
            val moduleH = ceil(cellHeight.toDouble()).toFloat().coerceAtLeast(cellHeight)

            for (y in 0 until rows) {
                val row = matrix[y]
                for (x in 0 until cols) {
                    if (row[x]) {
                        drawRect(
                            color = Color.Black,
                            topLeft = Offset(x * cellWidth, y * cellHeight),
                            size = Size(moduleW, moduleH),
                        )
                    }
                }
            }
        }
    }
}

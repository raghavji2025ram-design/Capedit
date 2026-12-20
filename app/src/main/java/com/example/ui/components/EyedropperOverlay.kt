package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.toHexString
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun EyedropperOverlay(
    frameBitmap: Bitmap,
    onColorPicked: (Color) -> Unit,
    onDismiss: () -> Unit
) {
    var normPos by remember { mutableStateOf(Offset(0.5f, 0.5f)) }

    val sampledColor = remember(frameBitmap, normPos) {
        val px = (normPos.x * (frameBitmap.width - 1)).toInt().coerceIn(0, frameBitmap.width - 1)
        val py = (normPos.y * (frameBitmap.height - 1)).toInt().coerceIn(0, frameBitmap.height - 1)
        Color(frameBitmap.getPixel(px, py))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CapBackground)
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel eyedropper", tint = CapTextPrimary)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(CapSheet)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(sampledColor)
                            .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = sampledColor.toHexString(includeAlpha = false),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp,
                        color = CapTextPrimary
                    )
                }
                IconButton(onClick = { onColorPicked(sampledColor) }) {
                    Icon(Icons.Rounded.Check, contentDescription = "Use sampled color", tint = CapTextPrimary)
                }
            }

            // Sampleable video frame
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            normPos = Offset(
                                (offset.x / size.width).coerceIn(0f, 1f),
                                (offset.y / size.height).coerceIn(0f, 1f)
                            )
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            normPos = Offset(
                                (change.position.x / size.width).coerceIn(0f, 1f),
                                (change.position.y / size.height).coerceIn(0f, 1f)
                            )
                        }
                    }
            ) {
                Image(
                    bitmap = frameBitmap.asImageBitmap(),
                    contentDescription = "Drag to sample color from video frame",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = normPos.x * size.width
                    val cy = normPos.y * size.height
                    // Magnified color ring
                    drawCircle(
                        color = sampledColor,
                        radius = 28.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 8.dp.toPx())
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 32.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.dp.toPx())
                    )
                    drawCircle(
                        color = Color.Black,
                        radius = 24.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }

            Button(
                onClick = { onColorPicked(sampledColor) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .height(50.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CapTextPrimary,
                    contentColor = CapBackground
                )
            ) {
                Text("Use this color", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.chatcapture

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.thoughtcrime.securesms.R

/**
 * A drawn tick in a circle, then a card that slides out of it.
 * The card stays three seconds. Tapping it opens the capture.
 */
@Composable
fun CaptureSavedNotice(
  onOpen: () -> Unit,
  onFinished: () -> Unit
) {
  val circle = remember { Animatable(0f) }
  val tick = remember { Animatable(0f) }
  val card = remember { Animatable(0f) }
  val color = MaterialTheme.colorScheme.primary

  LaunchedEffect(Unit) {
    circle.animateTo(1f, tween(durationMillis = 280, easing = FastOutSlowInEasing))
    tick.animateTo(1f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
    card.animateTo(1f, tween(durationMillis = 340, easing = FastOutSlowInEasing))
    delay(3_000)
    onFinished()
  }

  Row(
    modifier = Modifier.clickable(onClick = onOpen),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Canvas(modifier = Modifier.padding(6.dp).size(56.dp)) {
      val stroke = 3.dp.toPx()
      val inset = stroke
      val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
      val arcTopLeft = Offset(inset, inset)
      val radius = arcSize.minDimension / 2f
      drawCircle(
        color = color.copy(alpha = 0.16f * circle.value),
        radius = radius * circle.value,
        center = Offset(size.width / 2f, size.height / 2f)
      )
      drawArc(
        color = color,
        startAngle = -90f,
        sweepAngle = 360f * circle.value,
        useCenter = false,
        topLeft = arcTopLeft,
        size = arcSize,
        style = Stroke(width = stroke, cap = StrokeCap.Round)
      )
      if (tick.value > 0f) {
        val path = Path().apply {
          moveTo(size.width * 0.28f, size.height * 0.52f)
          lineTo(size.width * 0.44f, size.height * 0.68f)
          lineTo(size.width * 0.74f, size.height * 0.36f)
        }
        val measure = PathMeasure()
        measure.setPath(path, false)
        val segment = Path()
        measure.getSegment(0f, measure.length * tick.value, segment, true)
        drawPath(
          path = segment,
          color = color,
          style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
      }
    }
    if (card.value > 0.02f) {
      Surface(
        modifier = Modifier
          .width(156.dp * card.value)
          .height(44.dp)
          .clip(RoundedCornerShape(22.dp)),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(22.dp)
      ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
          if (card.value > 0.55f) {
            Text(
              text = stringResource(R.string.ChatCapture__view_capture),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(horizontal = 16.dp),
              maxLines = 1
            )
          }
        }
      }
    }
  }
}

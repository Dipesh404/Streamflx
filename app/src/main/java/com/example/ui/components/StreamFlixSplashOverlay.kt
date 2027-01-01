package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.StreamFlixAccent
import com.example.ui.theme.StreamFlixAccentGlow
import com.example.ui.theme.StreamFlixAccentSoft
import com.example.ui.theme.StreamFlixBackground
import com.example.ui.theme.StreamFlixBackgroundDeep
import com.example.ui.theme.StreamFlixTextMuted
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen cinematic animated splash overlay shown while the WebView finishes loading the
 * catalog in the background. Automatically completes once minimum display time has elapsed and
 * the page is ready (with a safety timeout so slow networks never stall launch).
 */
@Composable
fun StreamFlixSplashOverlay(
  isPageReady: Boolean,
  onSplashComplete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val wordmark = stringResource(id = R.string.splash_wordmark)
  val tagline = stringResource(id = R.string.splash_tagline)
  val credit = stringResource(id = R.string.splash_credit)

  val logoScale = remember { Animatable(0.55f) }
  val logoAlpha = remember { Animatable(0f) }
  val ringProgress = remember { Animatable(0f) }
  val letterReveals = remember { List(wordmark.length) { Animatable(0f) } }
  val taglineAlpha = remember { Animatable(0f) }
  val progressBar = remember { Animatable(0f) }

  val infiniteTransition = rememberInfiniteTransition(label = "ambient_glow")
  val glowPulse by
    infiniteTransition.animateFloat(
      initialValue = 0.88f,
      targetValue = 1.12f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "glow_pulse",
    )

  LaunchedEffect(Unit) {
    launch {
      logoAlpha.animateTo(1f, animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing))
    }
    launch {
      logoScale.animateTo(
        targetValue = 1f,
        animationSpec =
          spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
          ),
      )
    }
    launch {
      delay(120L)
      ringProgress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
      )
    }
    launch {
      delay(280L)
      letterReveals.forEachIndexed { index, anim ->
        launch {
          delay(index * 48L)
          anim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
          )
        }
      }
    }
    launch {
      delay(780L)
      taglineAlpha.animateTo(1f, animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing))
    }
    launch {
      progressBar.animateTo(1f, animationSpec = tween(durationMillis = 1750, easing = LinearEasing))
    }
  }

  LaunchedEffect(isPageReady) {
    val minWait = 1850L
    if (isPageReady) {
      delay(minWait)
      onSplashComplete()
    } else {
      delay(2900L)
      onSplashComplete()
    }
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          brush =
            Brush.radialGradient(
              colors = listOf(StreamFlixBackground, StreamFlixBackgroundDeep),
              radius = 1200f,
            )
        )
        .testTag("streamflix_splash_overlay"),
    contentAlignment = Alignment.Center,
  ) {
    // Atmospheric crimson cinema halo + expanding pulse ring behind the emblem
    Canvas(modifier = Modifier.size(300.dp)) {
      val center = Offset(size.width / 2f, size.height / 2f)
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(StreamFlixAccentGlow, StreamFlixAccentSoft, Color.Transparent),
            center = center,
            radius = (size.minDimension / 2f) * glowPulse,
          ),
        radius = (size.minDimension / 2f) * glowPulse,
        center = center,
      )
      if (ringProgress.value > 0f && ringProgress.value < 1f) {
        val ringAlpha = (1f - ringProgress.value) * 0.7f
        val ringRadius = 56.dp.toPx() + (ringProgress.value * 92.dp.toPx())
        drawCircle(
          color = StreamFlixAccent.copy(alpha = ringAlpha),
          radius = ringRadius,
          center = center,
          style = Stroke(width = 2.5.dp.toPx()),
        )
      }
    }

    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier.padding(horizontal = 32.dp),
    ) {
      Box(
        modifier =
          Modifier.size(104.dp)
            .scale(logoScale.value)
            .alpha(logoAlpha.value)
            .clip(RoundedCornerShape(26.dp))
            .background(StreamFlixBackground),
        contentAlignment = Alignment.Center,
      ) {
        Image(
          painter = painterResource(id = R.drawable.streamflix_icon_1798564696229),
          contentDescription = stringResource(id = R.string.splash_logo_description),
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      }

      Spacer(modifier = Modifier.height(24.dp))

      Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        wordmark.forEachIndexed { index, ch ->
          val reveal = letterReveals[index].value
          Text(
            text = ch.toString(),
            color = StreamFlixAccent,
            fontSize = 34.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 4.sp,
            modifier =
              Modifier.alpha(reveal)
                .offset(y = ((1f - reveal) * 14f).dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = tagline,
        color = StreamFlixTextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 3.5.sp,
        modifier = Modifier.alpha(taglineAlpha.value),
      )

      Spacer(modifier = Modifier.height(34.dp))

      // Sleek minimal crimson loading beam
      Canvas(
        modifier =
          Modifier.width(148.dp)
            .height(3.dp)
            .alpha(taglineAlpha.value.coerceAtLeast(0.45f))
      ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
          color = Color.White.copy(alpha = 0.12f),
          size = size,
          cornerRadius = radius,
        )
        val fillWidth = (size.width * progressBar.value).coerceAtLeast(0f)
        if (fillWidth > 0f) {
          drawRoundRect(
            brush =
              Brush.horizontalGradient(
                colors = listOf(StreamFlixAccent.copy(alpha = 0.55f), StreamFlixAccent),
              ),
            size = Size(fillWidth, size.height),
            cornerRadius = radius,
          )
        }
      }
    }

    Text(
      text = credit,
      color = StreamFlixTextMuted,
      fontSize = 12.sp,
      fontWeight = FontWeight.Medium,
      letterSpacing = 1.5.sp,
      modifier =
        Modifier.align(Alignment.BottomCenter)
          .windowInsetsPadding(WindowInsets.navigationBars)
          .padding(bottom = 24.dp)
          .alpha(taglineAlpha.value * 0.8f)
          .testTag("splash_credit_text"),
    )
  }
}

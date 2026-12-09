package com.mangatranslate.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mangatranslate.app.R
import com.mangatranslate.app.pipeline.BatchState
import com.mangatranslate.app.pipeline.PageState
import com.mangatranslate.app.pipeline.Status

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ResultScreen(
    batch: BatchState,
    onBack: () -> Unit,
    onRetry: (Int) -> Unit,
    onResume: () -> Unit,
    onSettings: () -> Unit,
    padding: PaddingValues,
) {
    val pager = rememberPagerState(pageCount = { batch.pages.size })
    val unfinished = batch.pages.count { it.status == Status.WAITING || it.status == Status.FAILED }

    Column(Modifier.fillMaxSize().padding(padding)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
            Text(
                stringResource(R.string.result_title, pager.currentPage + 1, batch.pages.size),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSettings) { Text(stringResource(R.string.action_settings)) }
        }

        if (batch.stoppedBy != null || unfinished > 0) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    batch.stoppedBy?.let { Text(stringResource(it.message()), color = MaterialTheme.colorScheme.onErrorContainer) }
                    if (unfinished > 0) {
                        Button(onClick = onResume) { Text(stringResource(R.string.action_resume, unfinished)) }
                    }
                }
            }
        }

        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), key = { it }) { index ->
            PageView(batch.pages[index], onRetry = { onRetry(index) })
        }

        Text(
            stringResource(R.string.result_hint) + "\n" + stringResource(R.string.result_saved_to),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(8.dp),
        )
    }
}

@Composable
private fun PageView(page: PageState, onRetry: () -> Unit) {
    var showOriginal by remember { mutableStateOf(false) }
    val translated = page.output
    val model = if (showOriginal || translated == null) page.source else translated

    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        ZoomableImage(model = model, onHold = { showOriginal = it })

        val badge = when {
            showOriginal && translated != null -> stringResource(R.string.result_original)
            page.status == Status.NO_TEXT -> stringResource(R.string.result_no_text)
            else -> null
        }
        if (badge != null) {
            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
            ) { Text(badge, color = Color.White, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) }
        }

        if (page.status == Status.FAILED || page.status == Status.WAITING) {
            Surface(
                color = Color.Black.copy(alpha = 0.75f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            ) {
                Column(
                    Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val text = page.reason?.let { stringResource(it.message()) } ?: stringResource(R.string.result_waiting)
                    Text(text, color = Color.White, textAlign = TextAlign.Center)
                    // 원인을 알려 줄 때 화면을 찍어 보내면 바로 알 수 있도록, 기술적인 설명을 작게 보여 준다.
                    page.detail?.let {
                        Text(
                            it,
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Button(onClick = onRetry) { Text(stringResource(R.string.action_retry_page)) }
                }
            }
        }
    }
}

/**
 * 두 손가락으로 확대하고, 확대된 동안에는 끌어서 옮긴다.
 * 확대하지 않았을 때의 한 손가락 끌기는 건드리지 않아, 좌우로 넘기는 동작이 그대로 된다.
 */
@Composable
private fun ZoomableImage(model: Any?, onHold: (Boolean) -> Unit) {
    // 원본/번역본을 바꿔 보여 줄 때도 같은 확대 상태를 유지한다.
    // (제스처 처리기가 이 상태 객체를 계속 붙잡고 있으므로 model 에 따라 새로 만들면 안 된다.)
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun clamp(o: Offset): Offset {
        val maxX = size.width * (scale - 1f) / 2f
        val maxY = size.height * (scale - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { onHold(true) },
                    onPress = {
                        tryAwaitRelease()
                        onHold(false)
                    },
                    onDoubleTap = {
                        scale = if (scale > 1f) 1f else 2.5f
                        offset = Offset.Zero
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                            offset = if (scale == 1f) Offset.Zero else clamp(offset + event.calculatePan())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

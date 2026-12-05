package com.bugenzhao.mnga.ui.photo

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import com.github.panpf.zoomimage.CoilZoomAsyncImage
import com.github.panpf.zoomimage.CoilZoomState
import com.github.panpf.zoomimage.rememberCoilZoomState
import com.github.panpf.zoomimage.compose.zoom.mouseZoom
import com.github.panpf.zoomimage.zoom.Edge
import com.github.panpf.zoomimage.zoom.ReadMode
import com.bugenzhao.mnga.ui.chrome.*
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun PhotoViewerOverlay(viewer: PhotoViewer, opening: PhotoOpening, origin: Offset) {
    LightSystemBars()
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val reduced = LocalReduceMotion.current
    val pager = rememberPagerState(initialPage = opening.index) { opening.items.size }
    val current = opening.items[pager.currentPage]
    val keys = remember(opening.items) { val seen = mutableMapOf<String, Int>(); opening.items.map { val k = "${it.id}_${it.postId}"; val n = (seen[k] ?: 0) + 1; seen[k] = n; "${k}_$n" } }
    val zooms = remember { mutableStateMapOf<Int, CoilZoomState>() }
    val glass = rememberHazeState()
    var pendingUrl by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingUrl?.let { savePhotoToGallery(context, it) }
        pendingUrl = null
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val size = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val opened = opening.items[opening.index]
        val aspect = opening.aspect.takeIf { it > 0 } ?: opening.from?.let { it.height / it.width } ?: 0f
        var far by remember { mutableStateOf(shownRect(size, aspect)) }
        var near by remember { mutableStateOf(opening.from?.translate(-origin)?.takeUnless { reduced }) }
        var flyingUrl by remember { mutableStateOf(opened.url) }
        var closing by remember { mutableStateOf(false) }
        var open by remember { mutableStateOf(false) }
        var drag by remember { mutableStateOf(Offset.Zero) }
        var rebound by remember { mutableStateOf<Job?>(null) }
        val progress = remember { Animatable(0f) }
        val scale = 1f - (drag.y.coerceAtLeast(0f) / size.height).coerceIn(0f, 1f) * .45f
        val fade = 1f - (abs(drag.y) / (size.height * .5f)).coerceIn(0f, 1f)
        var closingFade by remember { mutableFloatStateOf(1f) }
        LaunchedEffect(Unit) { progress.animateTo(1f, Motion.present(Motion.ProgressThreshold)); open = true }
        fun close(velocity: Velocity = Velocity.Zero) {
            if (closing) return
            val rect = zooms[pager.currentPage]?.zoomable?.contentDisplayRectF?.takeUnless { it.isEmpty } ?: far
            val center = Offset(size.width / 2, size.height / 2)
            far = Rect(center + (rect.topLeft - center) * scale + drag, Size(rect.width * scale, rect.height * scale))
            near = viewer.thumbnails[current.id]?.takeIf { it.visible && !reduced }?.bounds?.translate(-origin)
            flyingUrl = current.url
            closingFade = fade
            drag = Offset.Zero
            closing = true
            val speed = near?.let { flightSpeed(far, it, velocity) } ?: 0f
            scope.launch { progress.animateTo(0f, Motion.dismiss(Motion.ProgressThreshold), initialVelocity = speed); viewer.closed() }
        }
        val onClose by rememberUpdatedState<(Velocity) -> Unit> { close(it) }
        BackHandler(!closing) { close() }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = (progress.value * if (closing) closingFade else fade).coerceIn(0f, 1f) }.background(Color.Black).clickable { })
        if (!closing) {
            Box(Modifier.fillMaxSize().hazeSource(glass).graphicsLayer {
                alpha = if (open) 1f else 0f; translationX = drag.x; translationY = drag.y; scaleX = scale; scaleY = scale
            }.pointerInput(pager) {
                awaitEachGesture {
                    val down = awaitFirstDown(false, PointerEventPass.Initial)
                    val z = zooms[pager.currentPage]?.zoomable
                    if (!open || (z != null && (z.userTransform.scaleX > 1.01f || (z.scrollEdge.vertical != Edge.START && z.scrollEdge.vertical != Edge.BOTH)))) return@awaitEachGesture
                    rebound?.cancel()
                    val tracker = VelocityTracker()
                    var total = Offset.Zero
                    var active = false
                    var crossed = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } > 1) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (active) {
                                val v = tracker.calculateVelocity()
                                if (drag.y > 96.dp.toPx() || v.y > 900.dp.toPx()) onClose(v)
                                else rebound = scope.launch { Animatable(drag, Offset.VectorConverter).animateTo(Offset.Zero, Motion.settle(), initialVelocity = Offset(v.x, v.y)) { drag = value } }
                            }
                            break
                        }
                        val delta = change.positionChange()
                        if (!active) {
                            total += delta
                            if (total.y > viewConfiguration.touchSlop && abs(total.y) > abs(total.x) * 1.5f) active = true
                            else if (abs(total.x) > viewConfiguration.touchSlop || total.y < -viewConfiguration.touchSlop) break
                        }
                        if (active) {
                            change.consume(); drag += delta; tracker.addPosition(change.uptimeMillis, change.position)
                            val now = drag.y > 96.dp.toPx()
                            if (now != crossed) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); crossed = now }
                        }
                    }
                    if (active && drag != Offset.Zero && rebound?.isActive != true) rebound = scope.launch { Animatable(drag, Offset.VectorConverter).animateTo(Offset.Zero, Motion.settle()) { drag = value } }
                }
            }) {
                HorizontalPager(state = pager, key = { keys[it] }, pageSpacing = 16.dp, modifier = Modifier.fillMaxSize()) { page ->
                    val item = opening.items[page]
                    val zoom = rememberCoilZoomState()
                    LaunchedEffect(zoom) { zoom.zoomable.setReadMode(ReadMode.Default.copy(sizeType = ReadMode.SIZE_TYPE_VERTICAL)) }
                    DisposableEffect(page, zoom) { zooms[page] = zoom; onDispose { if (zooms[page] === zoom) zooms.remove(page) } }
                    var loading by remember(item.url) { mutableStateOf(true) }
                    val request = remember(item.url) { ImageRequest.Builder(context).data(item.url).placeholderMemoryCacheKey(opening.thumbnail.takeIf { page == opening.index }).build() }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CoilZoomAsyncImage(model = request, contentDescription = null, zoomState = zoom, modifier = Modifier.fillMaxSize().mouseZoom(zoom.zoomable), onTap = { onClose(Velocity.Zero) }, onState = { loading = it is AsyncImagePainter.State.Loading })
                        if (loading) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(40.dp))
                    }
                }
            }
        }
        if (!open || closing) {
            val rect = near?.let { androidx.compose.ui.geometry.lerp(it, far, progress.value.coerceIn(0f, 1f)) } ?: far
            AsyncImage(model = ImageRequest.Builder(context).data(flyingUrl).placeholderMemoryCacheKey(opening.thumbnail.takeIf { flyingUrl == opened.url }).build(), contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.rectLayout(rect).graphicsLayer { alpha = if (near == null) progress.value.coerceIn(0f, 1f) else 1f })
        }
        if (open && !closing) ProvideMediaGlass(glass) {
            PhotoChrome(current, pager.currentPage, opening.items.size, opening.floors, Modifier.graphicsLayer { alpha = fade },
                onFloor = { current.postId?.let { opening.floors?.show(it); scope.launch { delay(280); onClose(Velocity.Zero) } } },
                onShare = { sharePhoto(context, current.url) }, onSave = {
                    if (Build.VERSION.SDK_INT >= 29 || ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) savePhotoToGallery(context, current.url)
                    else { pendingUrl = current.url; permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
                }, onCopy = { copyPhotoLink(context, current.url) })
        }
    }
}

@Composable
private fun PhotoChrome(item: PhotoItem, index: Int, total: Int, floors: PhotoFloors?, modifier: Modifier, onFloor: () -> Unit, onShare: () -> Unit, onSave: () -> Unit, onCopy: () -> Unit) {
    val anchor = rememberOolongMenuAnchor()
    Box(modifier.fillMaxSize()) {
        if (total > 1) MediaGlassPill(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)) { Text("${index + 1} / $total", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), color = Color.White, fontSize = 13.sp) }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .6f)))).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            var expanded by remember(item.id) { mutableStateOf(false) }
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    item.author?.let { Text(it, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    if (floors != null && item.postId != null) Text(item.floor?.let { "${it}楼 ›" } ?: "跳转楼层 ›", Modifier.padding(start = 8.dp).clip(CircleShape).background(Color.White.copy(alpha = .16f)).clickable(onClick = onFloor).padding(horizontal = 10.dp, vertical = 3.dp), color = Color.White, fontSize = 12.sp)
                }
                item.text?.let { Text(it, Modifier.padding(top = 2.dp).animateContentSize().clickable { expanded = !expanded }, color = Color.White.copy(alpha = .85f), fontSize = 13.sp, maxLines = if (expanded) 8 else 2, overflow = TextOverflow.Ellipsis) }
            }
            MediaGlassActions {
                IconButton(onClick = onShare) { Icon(Icons.Default.Share, "分享", tint = Color.White) }
                IconButton(onClick = onSave) { Icon(Icons.Default.Download, "保存相册", tint = Color.White) }
                IconButton(onClick = { anchor.show("更多", listOf(OolongMenuItem("复制链接", onClick = onCopy))) }, modifier = Modifier.oolongMenuAnchor(anchor)) { Icon(Icons.Default.MoreHoriz, "更多", tint = Color.White) }
            }
        }
    }
}

@Composable
internal fun LightSystemBars() {
    val view = LocalView.current
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        val status = controller.isAppearanceLightStatusBars
        val navigation = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = false; controller.isAppearanceLightNavigationBars = false
        onDispose { controller.isAppearanceLightStatusBars = status; controller.isAppearanceLightNavigationBars = navigation }
    }
}
private tailrec fun Context.findActivity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.findActivity(); else -> null }
private fun shownRect(size: Size, aspect: Float): Rect {
    if (aspect <= 0f || size.width <= 0f || size.height <= 0f) return Rect(Offset.Zero, size)
    return if (aspect > size.height / size.width) Rect(0f, 0f, size.width, size.width * aspect) else { val h = size.width * aspect; Rect(0f, (size.height - h) / 2, size.width, (size.height + h) / 2) }
}
private fun Modifier.rectLayout(rect: Rect) = layout { measurable, _ ->
    val w = rect.width.roundToInt().coerceAtLeast(0); val h = rect.height.roundToInt().coerceAtLeast(0)
    val p = measurable.measure(Constraints.fixed(w, h)); layout(w, h) { p.place(rect.left.roundToInt(), rect.top.roundToInt()) }
}
private fun flightSpeed(from: Rect, to: Rect, velocity: Velocity): Float {
    val way = to.center - from.center; val length = way.getDistance()
    if (length < 1f) return 0f
    return -(((velocity.x * way.x + velocity.y * way.y) / length).coerceAtLeast(0f) / length).coerceAtMost(8f)
}

package xyz.activityplus.android.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.activityplus.android.core.Contrast
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.ui.theme.BannerBrush
import xyz.activityplus.android.ui.theme.LocalSurfaces
import xyz.activityplus.android.ui.theme.forGraphic

/** Corners of everything that is a card; rows that are not quite a card use [RowShape]. */
val CardCorner = 24.dp
val CardShape = RoundedCornerShape(CardCorner)
val RowShape = RoundedCornerShape(18.dp)

/** Points to where a tap leads. Decoration: the row it sits in says so itself. Mirrored in right-to-left layouts. */
@Composable
fun Chevron(modifier: Modifier = Modifier, tint: Color = LocalSurfaces.current.muted) {
    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = tint, modifier = modifier.size(22.dp))
}

/** An icon on a soft tile of its own colour: the mark of a card or an entry row. */
@Composable
fun IconTile(icon: ImageVector, color: Color, size: Dp = 36.dp) {
    val s = LocalSurfaces.current
    // On its own tint the plain colour can fall short of 3:1, as the text of a Badge can.
    val tint = remember(color, s) {
        val c = color.toArgb()
        Color(Contrast.ensure(c, Contrast.GRAPHIC, Contrast.over(c, s.card.toArgb(), TILE_ALPHA)))
    }
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(color.copy(alpha = TILE_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.58f))
    }
}

internal const val TILE_ALPHA = 0.15f

/**
 * Header of a half-width card: the title and a quiet caption under it, beside the icon. A title too
 * long for that ("Arbeitsspeicher") moves below the icon, where it has the whole width of the card.
 */
@Composable
fun TileHeader(title: String, color: Color, icon: ImageVector, caption: String?) {
    Layout(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
        content = {
            IconTile(icon, color, TileSize)
            Text(title, style = MaterialTheme.typography.titleMedium, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (caption != null) Note(caption)
        },
    ) { measurables, c ->
        val gap = 8.dp.roundToPx()
        // Fixed, not measured: a card's row asks for the height only, and then widths are made up.
        val tileSize = TileSize.roundToPx()
        val tile = measurables[0].measure(Constraints(maxWidth = tileSize))
        val titleWidth = measurables[1].maxIntrinsicWidth(Constraints.Infinity)
        val width = if (c.hasBoundedWidth) c.maxWidth else tileSize + gap + measurables.drop(1).maxOf { it.maxIntrinsicWidth(Constraints.Infinity) }
        val beside = titleWidth <= width - tileSize - gap
        val text = Constraints(maxWidth = if (beside) width - tileSize - gap else width)
        val lines = measurables.drop(1).map { it.measure(text) }
        val linesHeight = lines.sumOf { it.height }
        val below = 8.dp.roundToPx()
        val height = if (beside) maxOf(tileSize, linesHeight) else tileSize + below + linesHeight
        layout(width, height) {
            tile.placeRelative(0, if (beside) (height - tileSize) / 2 else 0)
            var y = if (beside) (height - linesHeight) / 2 else tileSize + below
            lines.forEach { it.placeRelative(if (beside) tileSize + gap else 0, y); y += it.height }
        }
    }
}

private val TileSize = 32.dp

/** Icon, title, one line and a chevron: the way to another page. Without [onClick] it only informs. */
@Composable
fun LinkCard(icon: ImageVector, color: Color, title: String, caption: String, onClick: (() -> Unit)?) {
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, color)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Note(caption)
            }
            if (onClick != null) {
                Spacer(Modifier.width(8.dp))
                Chevron()
            }
        }
    }
}

/** The brand gradient with a sentence on it: the verdict on the overview and the weekly headline. */
@Composable
fun HeroBanner(
    label: String,
    title: String,
    icon: ImageVector,
    body: String? = null,
    footer: String? = null,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(BannerBrush)
            .drawBehind {
                // Only ever darker than the gradient, so the white text on top can only gain contrast.
                val shade = Color.Black.copy(alpha = 0.07f)
                drawCircle(shade, radius = size.height * 0.95f, center = Offset(size.width * 0.98f, size.height * 0.05f))
                drawCircle(shade, radius = size.height * 0.55f, center = Offset(size.width * 0.98f, size.height * 0.05f))
            }
            .let { if (onClick != null) it.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else it }
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            if (onClick != null) Chevron(tint = Color.White)
        }
        Spacer(Modifier.height(12.dp))
        Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall)
        if (body != null) {
            Spacer(Modifier.height(4.dp))
            Text(body, color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (footer != null) {
            Spacer(Modifier.height(10.dp))
            Text(footer, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * A share as a ring, open at the bottom, with [content] in the middle. A screen reader gets [label]
 * and the percentage as one progress value; the content only repeats it.
 */
@Composable
fun LevelRing(fraction: Double, color: Color, label: String, size: Dp = 116.dp, content: @Composable BoxScope.() -> Unit) {
    val f = fraction.toFloat().coerceIn(0f, 1f)
    val track = LocalSurfaces.current.cardRaised
    val arc = color.forGraphic()
    val spoken = Format.percent(f.toDouble())
    Box(
        Modifier.size(size).clearAndSetSemantics {
            contentDescription = label
            stateDescription = spoken
            progressBarRangeInfo = ProgressBarRangeInfo(f, 0f..1f)
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val w = 11.dp.toPx()
            val box = Size(this.size.width - w, this.size.height - w)
            val stroke = Stroke(w, cap = StrokeCap.Round)
            drawArc(track, RING_START, RING_SWEEP, useCenter = false, topLeft = Offset(w / 2, w / 2), size = box, style = stroke)
            if (f > 0f) drawArc(arc, RING_START, RING_SWEEP * f, useCenter = false, topLeft = Offset(w / 2, w / 2), size = box, style = stroke)
        }
        content()
    }
}

private const val RING_SWEEP = 280f
private const val RING_START = 90f + (360f - RING_SWEEP) / 2

/** Choices as pills. All of them visible, wrapped over as many lines as they need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> Pill(label(o), o == selected) { onSelect(o) } }
    }
}

/**
 * The same pills on one line that scrolls sideways, for the filters above a list: the list is what
 * the page is for. The side with more to come fades out, and the selected pill is scrolled into view.
 * With large text they wrap instead, where one line would show little more than one pill.
 */
@Composable
fun <T> ScrollChips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    if (LocalDensity.current.fontScale >= LARGE_TEXT) {
        Chips(options, selected, label, onSelect)
        return
    }
    val scroll = rememberScrollState()
    val lefts = remember { mutableStateMapOf<Int, Int>() }
    val index = options.indexOf(selected)
    val left = lefts[index]
    LaunchedEffect(index, left) { if (left != null) scroll.animateScrollTo((left - scroll.viewportSize / 3).coerceAtLeast(0)) }
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val w = 28.dp.toPx()
                // Physical sides: the scroll position runs from the right edge in right-to-left layouts.
                val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                val moreLeft = if (rtl) scroll.canScrollForward else scroll.canScrollBackward
                val moreRight = if (rtl) scroll.canScrollBackward else scroll.canScrollForward
                if (moreLeft) drawRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), endX = w), size = Size(w, size.height), blendMode = BlendMode.DstIn,
                )
                if (moreRight) drawRect(
                    Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - w, endX = size.width),
                    topLeft = Offset(size.width - w, 0f), size = Size(w, size.height), blendMode = BlendMode.DstIn,
                )
            }
            .horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { i, o ->
            Box(Modifier.onPlaced { lefts[i] = it.positionInParent().x.toInt() }) { Pill(label(o), o == selected) { onSelect(o) } }
        }
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val s = LocalSurfaces.current
    val scheme = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = s.card, labelColor = scheme.onSurface,
            selectedContainerColor = scheme.primary, selectedLabelColor = scheme.onPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selected, borderColor = s.line, selectedBorderColor = Color.Transparent),
    )
}

/** Two to five short choices of which one always holds (a time range), as one control over the full width. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    if (LocalDensity.current.fontScale >= LARGE_TEXT) {
        Chips(options, selected, label, onSelect)
        return
    }
    val s = LocalSurfaces.current
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(CircleShape).background(s.card).cardEdge(CircleShape).selectableGroup().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            // The touch target is the full 48 dp, the visible segment a little less.
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = MinTouch).clip(CircleShape)
                    .selectable(on, role = Role.RadioButton) { onSelect(o) }
                    .padding(vertical = 4.dp)
                    .let { if (on) it.clip(CircleShape).background(scheme.primaryContainer) else it }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(o), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (on) scheme.onPrimaryContainer else s.muted,
                )
            }
        }
    }
}

/**
 * The surface behind row [index] of [count] rows that together look like one card: only the outer
 * corners are round, with a hairline between the rows. The rows stay separate items of a lazy list.
 */
@Composable
fun Modifier.groupedRow(index: Int, count: Int): Modifier {
    val s = LocalSurfaces.current
    val first = index == 0
    val last = index == count - 1
    val r = CardCorner
    val shape = RoundedCornerShape(
        topStart = if (first) r else 0.dp, topEnd = if (first) r else 0.dp,
        bottomStart = if (last) r else 0.dp, bottomEnd = if (last) r else 0.dp,
    )
    return clip(shape).background(s.card).drawBehind {
        val px = 1.dp.toPx()
        val c = r.toPx()
        // One tall outline of which this row shows its part.
        val top = if (first) px / 2 else -2 * c
        val bottom = if (last) size.height - px / 2 else size.height + 2 * c
        clipRect {
            drawRoundRect(s.line, Offset(px / 2, top), Size(size.width - px, bottom - top), CornerRadius(c), style = Stroke(px))
        }
        if (!last) drawLine(s.line, Offset(68.dp.toPx(), size.height - px / 2), Offset(size.width - 16.dp.toPx(), size.height - px / 2), px)
    }
}

/** The hairline around a card: it separates cards of the same colour (a card on a sheet) and gives the flat surfaces an edge. */
@Composable
internal fun Modifier.cardEdge(shape: RoundedCornerShape = CardShape): Modifier = border(1.dp, LocalSurfaces.current.line, shape)

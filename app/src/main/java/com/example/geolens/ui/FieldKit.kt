package com.example.geolens.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.example.geolens.ui.theme.*

val palette @Composable get() = MaterialTheme.colorScheme
val type @Composable get() = MaterialTheme.typography
val gutter @Composable get() = FieldSpace.gutter

@Composable
fun Page(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = gutter)
        .padding(top = 8.dp, bottom = FieldSpace.section),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = type.displaySmall)
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 8.dp).semantics { heading() }, style = type.headlineSmall)
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = palette.onSurfaceVariant) {
    Text(text, modifier, color, style = type.bodyMedium)
}

@Composable
fun Kicker(text: String, color: Color = palette.tertiary) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(18.dp, 2.dp).background(Clay))
        Text(text, style = type.labelLarge, color = color, letterSpacing = 1.sp)
    }
}

@Composable
fun Action(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    mark: Mark? = null, secondary: Boolean = false, enabled: Boolean = true,
    color: Color = palette.primary, ink: Color = palette.onPrimary, expand: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val scale by animateFloatAsState(if (pressed && !reduced) .975f else 1f,
        animationSpec = if (reduced) snap() else tween(100), label = "按压")
    val width = if (expand) modifier.fillMaxWidth() else modifier
    Button(onClick, width.scale(scale).heightIn(min = 50.dp), enabled = enabled,
        interactionSource = interaction, shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (secondary) Color.Transparent else color,
            contentColor = if (secondary) color else ink,
        ), border = if (secondary) BorderStroke(1.dp, palette.outlineVariant) else null,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        if (mark != null) { Glyph(mark, 20.dp); Spacer(Modifier.width(8.dp)) }
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 23.sp)
    }
}

@Composable
fun Link(label: String, onClick: () -> Unit, mark: Mark? = null, tint: Color = palette.primary) {
    Row(Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick)
        .sizeIn(minWidth = 48.dp, minHeight = 48.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (mark != null) Glyph(mark, 20.dp, tint)
        Text(label, style = type.labelLarge, color = tint)
    }
}

@Composable
fun BackLink(onBack: () -> Unit) = Link("返回", onBack, Mark.Back)

@Composable
fun IndexRow(mark: Mark, label: String, hint: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Glyph(mark, tint = palette.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = type.titleMedium)
            hint?.let { Note(it) }
        }
        Glyph(Mark.Next, 18.dp, palette.onSurfaceVariant)
    }
}

@Composable
fun ToggleRow(label: String, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(value, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f))
        Switch(value, null, enabled = enabled, thumbContent = if (value) {{ Glyph(Mark.Check, 16.dp) }} else null)
    }
}

@Composable
fun Notice(text: String, error: Boolean = false, mark: Mark = Mark.Info) {
    val color = if (error) palette.error else palette.primary
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
        .padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Glyph(mark, 20.dp, color)
        Note(text, color = color)
    }
}

@Composable
fun EmptyState(mark: Mark, title: String, detail: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Glyph(mark, 40.dp, palette.primary)
        Heading(title)
        Note(detail)
    }
}

@Composable
fun Skeleton(label: String?, modifier: Modifier = Modifier) {
    val alpha = if (LocalReducedMotion.current) .52f else {
        val pulse = rememberInfiniteTransition(label = "读取中")
        val amount by pulse.animateFloat(.25f, .58f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "明暗")
        amount
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        if (label != null) Note(label, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        for (fraction in listOf(.95f, .66f)) {
            Box(Modifier.fillMaxWidth(fraction).height(12.dp).background(palette.outlineVariant.copy(alpha = alpha), MaterialTheme.shapes.small))
        }
    }
}

@Composable
fun PhotoCover(
    image: Int, minHeight: Dp, modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxWidth().heightIn(min = minHeight).clip(MaterialTheme.shapes.medium).background(Night),
        contentAlignment = Alignment.BottomStart) {
        Image(painterResource(image), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color.Transparent, .55f to Color(0x80202B21), 1f to Color(0xE00A1811))))
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
        }
    }
}

@Composable
fun ConfirmSheet(
    title: String, body: String, confirm: String, cancel: String,
    onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false,
) {
    AlertDialog(onDismiss, containerColor = palette.surface, title = { Text(title, style = type.headlineSmall) },
        text = { Note(body, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { Action(confirm, onConfirm, expand = false, color = if (destructive) palette.error else palette.primary,
            ink = if (destructive) palette.onError else palette.onPrimary) },
        dismissButton = { Link(cancel, onDismiss) })
}

@Composable
fun PermissionSettings() {
    val context = androidx.compose.ui.platform.LocalContext.current
    Link("前往系统设置", {
        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            "package:${context.packageName}".toUri()))
    }, Mark.Settings)
}

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.polbox

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.util.Locale

val OK = Color(0xFF3ED39B)
val BAD = Color(0xFFFF7B76)
fun fa(n: Int): String = NumberFormat.getInstance(Locale("fa")).format(n)
fun gb(n: Long): String = String.format(Locale.US, "%.1f GB", n / 1073741824.0)

/** دایره‌ی اتصال: تصویر پل، با اتصال سبز می‌شود و هاله می‌زند */
@Composable
fun Orb(on: Boolean, busy: Boolean, onClick: () -> Unit) {
    val acc = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outline
    val ring by animateColorAsState(if (on) OK else if (busy) acc else line, tween(500), label = "ring")
    val tint by animateFloatAsState(if (on) 1f else 0f, tween(700), label = "tint")
    val inf = rememberInfiniteTransition(label = "halo")
    val h1 by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "h1")
    val h2 by inf.animateFloat(0f, 1f,
        infiniteRepeatable(tween(2600, easing = LinearEasing), initialStartOffset = StartOffset(1300)), label = "h2")
    Box(
        Modifier.size(280.dp)
            .semantics { contentDescription = "اتصال یا قطع اتصال"; role = Role.Button }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = 98.dp.toPx() + 9.dp.toPx()
            if (on) listOf(h1, h2).forEach { p ->
                drawCircle(OK.copy(alpha = .6f * (1 - p)), r * (1f + .3f * p), style = Stroke(3.dp.toPx()))
            }
            drawCircle(ring, r, style = Stroke(5.dp.toPx()))
        }
        Canvas(Modifier.size(196.dp).clip(CircleShape)) { drawBridge(tint) }
    }
}

private fun DrawScope.drawBridge(tint: Float) {
    val s = size.width / 200f
    fun o(x: Float, y: Float) = Offset(x * s, y * s)
    fun q(a: Offset, c: Offset, b: Offset, t: Float) = Offset(
        (1 - t) * (1 - t) * a.x + 2 * t * (1 - t) * c.x + t * t * b.x,
        (1 - t) * (1 - t) * a.y + 2 * t * (1 - t) * c.y + t * t * b.y)
    drawRect(Brush.verticalGradient(listOf(Color(0xFF16224A), Color(0xFF7B5C92), Color(0xFFF5A860)), 0f, 126 * s))
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF2C8), Color(0xCCFFC977), Color.Transparent), o(146f, 110f), 46 * s), 46 * s, o(146f, 110f))
    drawCircle(Color(0xFFFFE6AC), 11 * s, o(146f, 112f))
    val hills = Path().apply {
        moveTo(0f, 128 * s); lineTo(0f, 112 * s)
        quadraticBezierTo(20 * s, 100 * s, 42 * s, 110 * s); quadraticBezierTo(65 * s, 118 * s, 88 * s, 106 * s)
        quadraticBezierTo(110 * s, 98 * s, 130 * s, 112 * s); quadraticBezierTo(170 * s, 120 * s, 200 * s, 104 * s)
        lineTo(200 * s, 128 * s); close()
    }
    drawPath(hills, Color(0xD93B3560))
    drawRect(Brush.verticalGradient(listOf(Color(0xFF3A3F6B), Color(0xFF0F1A38)), 126 * s, 200 * s), o(0f, 126f), Size(200 * s, 74 * s))
    listOf(138f to 132f, 132f to 139f, 140f to 146f, 134f to 154f).forEachIndexed { i, (x, y) ->
        drawLine(Color(0x80FFBD78), o(x, y), o(x + 22f - i * 3f, y), 1.2f * s)
    }
    for (x in listOf(58f, 136f)) {
        drawRect(Color(0xFFC4452F), o(x, 48f), Size(8 * s, 82 * s))
        drawRect(Color(0xFF9C2F20), o(x, 62f), Size(8 * s, 3 * s))
        drawRect(Color(0xFF9C2F20), o(x, 80f), Size(8 * s, 3 * s))
    }
    val a = o(62f, 50f); val b = o(140f, 50f); val mc = o(101f, 120f)
    val lA = o(-6f, 112f); val lC = o(30f, 100f); val rB = o(206f, 112f); val rC = o(172f, 100f)
    val cable = Path().apply {
        moveTo(a.x, a.y); quadraticBezierTo(mc.x, mc.y, b.x, b.y)
        moveTo(a.x, a.y); quadraticBezierTo(lC.x, lC.y, lA.x, lA.y)
        moveTo(b.x, b.y); quadraticBezierTo(rC.x, rC.y, rB.x, rB.y)
    }
    drawPath(cable, Color(0xFFE0583C), style = Stroke(1.8f * s))
    fun sus(p0: Offset, c: Offset, p1: Offset, n: Int) {
        for (i in 1 until n) { val p = q(p0, c, p1, i / n.toFloat()); drawLine(Color(0xD9EBA070), p, Offset(p.x, 119 * s), .7f * s) }
    }
    sus(a, mc, b, 12); sus(lA, lC, a, 7); sus(b, rC, rB, 7)
    drawRect(Color(0xFF241C2E), o(-2f, 118f), Size(204 * s, 4 * s))
    var x = 4f
    while (x < 200f) { drawCircle(Color(0xFFFFE7A6), .8f * s, o(x, 117f)); x += 11f }
    drawRect(Color(0xFF8A94A6).copy(alpha = .55f * (1 - tint)))
    drawRect(Color(0xFF0AA064).copy(alpha = .45f * tint))
}

@Composable
fun GroupCard(
    g: Group, selMode: Boolean, picked: MutableList<String>, selectedId: String?,
    onChanged: () -> Unit, onPick: (Server) -> Unit, onSync: () -> Unit
) {
    Card(Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(18.dp)) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { g.open = !g.open; onChanged() }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selMode) {
                    val all = g.servers.isNotEmpty() && g.servers.all { it.id in picked }
                    Checkbox(all, { c -> g.servers.forEach { s -> picked.remove(s.id); if (c) picked.add(s.id) } })
                } else Text(if (g.open) "⌄" else "›", fontSize = 20.sp)
                Column(Modifier.weight(1f)) {
                    Text("${g.name} (${fa(g.servers.size)})", fontWeight = FontWeight.Bold)
                    if (g.total >= 0) {
                        val pct = if (g.total > 0) (g.used.toFloat() / g.total).coerceIn(0f, 1f) else 0f
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(progress = { pct }, Modifier.fillMaxWidth().height(5.dp),
                            color = if (pct > .9f) BAD else MaterialTheme.colorScheme.primary)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            val small = MaterialTheme.typography.labelSmall
                            Text("مصرف‌شده: ${gb(g.used)}", style = small)
                            Text("کل حجم: " + if (g.total > 0) gb(g.total) else "نامحدود", style = small)
                            Text("باقی‌مانده: " + if (g.total > 0) gb(maxOf(0L, g.total - g.used)) else "∞", style = small)
                        }
                    }
                }
                if (g.url != null && !selMode) TextButton(onSync) { Text("⟳", fontSize = 22.sp) }
            }
            if (g.open) g.servers.forEach { s ->
                HorizontalDivider()
                val on = s.id == selectedId && !selMode
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = .12f) else Color.Transparent)
                        .clickable {
                            if (selMode) { if (s.id in picked) picked.remove(s.id) else picked.add(s.id) } else onPick(s)
                        }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selMode) Checkbox(s.id in picked, { c -> if (c) picked.add(s.id) else picked.remove(s.id) })
                    Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(8.dp)) {
                        Text(s.proto.uppercase(), fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${s.host}:${s.port} · ${s.params["type"] ?: s.params["net"] ?: "tcp"}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val p = s.ping
                    Text(
                        when { p == null -> "—"; p == -2 -> "..."; p == -1 -> "✗"; else -> "${fa(p)} ms" },
                        color = when { p == null || p == -2 -> MaterialTheme.colorScheme.onSurfaceVariant
                            p in 0..149 -> OK; p in 150..299 -> Color(0xFFD99A1C); else -> BAD },
                        fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

package com.rpgengine.app.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class Bulletin(val id: String, val date: LocalDate, val title: String, val body: String,
                    val action: String = "知道了", val festive: Boolean = false)

// Keep published IDs stable. Adding a new entry does not reset earlier read receipts.
object Bulletins {
    val entries = listOf(
        Bulletin("new-year-2027", LocalDate.of(2027, 1, 1), "2027，新年快乐",
            """如果能给过去的一年存个档，你会选哪一天？

也许是一个特别的日子，也许只是某个平常的晚上，有人陪你把故事讲到了很晚。

新的一年，愿你在幻境里遇见惦念的角色，在现实里也有人惦念你。愿你有勇气走一条没走过的路，也有底气按自己的节奏，慢慢写下去。

谢谢你来幻境。新的一章，等你落笔。""", "收下祝福", festive = true)
    )

    fun published(today: LocalDate, seen: Set<String>) =
        entries.filter { it.date <= today || it.id in seen }.sortedByDescending { it.date }

    fun pending(today: LocalDate, seen: Set<String>) =
        published(today, seen).firstOrNull { it.id !in seen }

    fun receipts(prefs: SharedPreferences) = entries.filter { prefs.getBoolean(it.id, false) }.map { it.id }.toSet()
}

@Composable
fun BulletinHost(
    prefs: SharedPreferences = LocalContext.current.getSharedPreferences("bulletin_receipts", Context.MODE_PRIVATE),
    currentDate: () -> LocalDate = { LocalDate.now() },
    content: @Composable (List<Bulletin>, (Bulletin) -> Unit) -> Unit
) {
    val todayProvider by rememberUpdatedState(currentDate)
    val owner = LocalLifecycleOwner.current
    var available by remember { mutableStateOf(emptyList<Bulletin>()) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    DisposableEffect(owner, prefs) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val today = todayProvider()
                val seen = Bulletins.receipts(prefs)
                available = Bulletins.published(today, seen)
                if (openId == null) openId = Bulletins.pending(today, seen)?.id
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    content(available) { openId = it.id }
    available.firstOrNull { it.id == openId }?.let { bulletin ->
        BulletinDialog(bulletin, { openId = null }) {
            if (!prefs.getBoolean(bulletin.id, false)) prefs.edit().putBoolean(bulletin.id, true).apply()
        }
    }
}

@Composable
fun BulletinRow(bulletin: Bulletin, open: (Bulletin) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable { open(bulletin) }.padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.MailOutline, null, Modifier.size(20.dp), tint = colors.primary)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(bulletin.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("幻境公告  ·  " + bulletin.date.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")),
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
fun BulletinDialog(bulletin: Bulletin, close: () -> Unit, displayed: () -> Unit) {
    Dialog(onDismissRequest = close) {
        LaunchedEffect(bulletin.id) { displayed() }
        Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (bulletin.festive) Celebration(bulletin.title)
                else Text(bulletin.title, Modifier.padding(22.dp), style = MaterialTheme.typography.headlineMedium)
                Column(Modifier.padding(horizontal = 23.dp, vertical = 20.dp)) {
                    SelectionContainer { Text(bulletin.body, fontSize = 15.sp, lineHeight = 24.sp) }
                    Text("幻境  ·  " + bulletin.date.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")),
                        modifier = Modifier.align(Alignment.End).padding(top = 14.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    Button(onClick = close, modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
                        Text(bulletin.action)
                    }
                }
            }
        }
    }
}

@Composable
private fun Celebration(title: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = 128.dp)
        .background(Brush.linearGradient(listOf(Color(0xFF171B56),Color(0xFF483EC0),Color(0xFF788DFF))))) {
        Canvas(Modifier.matchParentSize()) {
            val gold = Color(0xFFFFDE9F)
            fun burst(x: Float, y: Float, r: Float, count: Int, color: Color) {
                val center = Offset(size.width*x,size.height*y)
                repeat(count) { i ->
                    val angle = 2*PI*i/count
                    val ray = Offset(cos(angle).toFloat(),sin(angle).toFloat())*r.dp.toPx()
                    drawLine(color.copy(alpha = if(i%2==0) .96f else .58f),center+ray*.23f,
                        center+ray*(if(i%2==0) .84f else .62f),1.3.dp.toPx(),StrokeCap.Round)
                    if(i%2==0) drawCircle(color,1.2.dp.toPx(),center+ray)
                }
            }
            burst(.82f,.33f,42f,26,gold)
            burst(.57f,.21f,16f,14,Color.White)
            repeat(27) { i ->
                val p=Offset(size.width*((i*37+3)%101)/101f,size.height*((i*71+8)%101)/101f)
                if(p.y < size.height*.32f || p.x>size.width*.76f) drawCircle(Color.White.copy(alpha=.65f),1.dp.toPx(),p)
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal=23.dp, vertical=19.dp)) {
            Text("来自幻境的一封信", color=Color(0xFFFFE3AE),style=MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Text(title, fontSize=24.sp, lineHeight=32.sp, fontWeight=FontWeight.Bold,color=Color.White)
        }
    }
}

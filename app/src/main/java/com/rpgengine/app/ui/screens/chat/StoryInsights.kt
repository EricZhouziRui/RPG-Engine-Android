package com.rpgengine.app.ui.screens.chat

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rpgengine.app.data.local.entity.MemoryNodeEntity
import com.rpgengine.app.data.local.dao.RequestStats
import com.rpgengine.app.di.AppContainer
import com.rpgengine.app.domain.memory.Tie
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import kotlin.math.*

@Composable
internal fun RelationMap(ties:List<Tie>,selected:String?,onSelect:(String?)->Unit) {
    val edges=ties.filter { it.kind!="知情" && it.kind!="排除" }
    val names=edges.flatMap { listOf(it.from,it.to) }.distinct().take(10)
    if(names.size<2) return
    val color=MaterialTheme.colorScheme.primary
    val pts=names.indices.map { n ->
        val a=2*PI*n/names.size + (if(names.size%2==0) 0.0 else -PI/2)
        Offset(.5f+.36f*cos(a).toFloat(), .5f+.38f*sin(a).toFloat())
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(if(names.size==2) 78.dp else if(names.size>6) 256.dp else 192.dp)) {
        val w=maxWidth
        val h=maxHeight
        Canvas(Modifier.fillMaxSize()) {
            fun point(i:Int) = Offset(size.width*pts[i].x,size.height*pts[i].y)
            for(t in edges) {
                val i=names.indexOf(t.from)
                val j=names.indexOf(t.to)
                if(i<0 || j<0 || i==j) continue
                val a=point(i)
                val b=point(j)
                val focused=selected==null || selected==t.from || selected==t.to
                val ink=color.copy(alpha=if (!focused) .10f else if(t.kind=="态度") .95f else .48f)
                drawLine(ink,a,b,2.dp.toPx(),StrokeCap.Round)
                if(t.kind!="共同关系") {
                    val mid=(a+b)*.5f
                    val u=(b-a)/((b-a).getDistance().coerceAtLeast(1f))
                    val v=Offset(-u.y,u.x)
                    val tip=mid+u*6.dp.toPx()
                    for(side in listOf(-1f,1f)) drawLine(ink,tip,mid-u*2.dp.toPx()+v*(side*5.dp.toPx()),2.dp.toPx())
                }
            }
        }
        names.forEachIndexed { i,name ->
            val picked=name==selected
            val width=minOf(68.dp,w*.265f)
            Box(Modifier.offset(w*pts[i].x-width/2,h*pts[i].y-17.dp).size(width,34.dp)
                .background(if(picked)color else MaterialTheme.colorScheme.surface,RoundedCornerShape(17.dp))
                .clickable { onSelect(if(picked)null else name) }, contentAlignment=Alignment.Center){
                Text(name,style=MaterialTheme.typography.labelLarge,maxLines=1,overflow=TextOverflow.Ellipsis,
                    color=if(picked)MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
internal fun Evolution(history:List<Feeling>,frame:Feeling,axis:String) {
    val values=history.asReversed().mapNotNull { frame.previousLevel(it,axis) }
    if(values.size<2)return
    val ink=MaterialTheme.colorScheme.primary
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Text("近期 "+values.joinToString(" → "),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(Modifier.weight(1f).height(30.dp)) {
            val pts=values.mapIndexed { i,n -> Offset(size.width*i/(values.size-1),size.height*(.9f-.16f*n)) }
            pts.zipWithNext().forEach { (a,b)->drawLine(ink,a,b,1.6.dp.toPx()) }
            pts.forEach { drawCircle(ink,2.5.dp.toPx(),it) }
        }
    }
}

@Composable
internal fun EditMemory(c:AppContainer,m:MemoryNodeEntity) {
    val scope=rememberCoroutineScope()
    var edit by remember {mutableStateOf(false)}
    var text by remember(m.content){mutableStateOf(m.content)}
    val dao=c.database.memoryDao()
    Row {
        TextButton(onClick={scope.launch { dao.pin(m.sessionId,m.id,!m.pinned) }}) { Text(if(m.pinned)"取消固定" else "固定") }
        TextButton(onClick={text=m.content;edit=true}) { Text("纠正") }
    }
    if(edit) AlertDialog(onDismissRequest={edit=false},title={Text("纠正记忆")},text={
        Column {
            Text("原聊天保留。修正后优先参考这条记忆，并固定以防自动覆盖。",style=MaterialTheme.typography.bodyMedium)
            OutlinedTextField(text,{text=it.take(350)},maxLines=7)
        }
    },confirmButton={TextButton(enabled=text.isNotBlank(),onClick={scope.launch {
        dao.correct(m.sessionId,m.id,text.trim(),System.currentTimeMillis())
        edit=false
    }}){Text("保存")}},dismissButton={TextButton(onClick={edit=false}){Text("取消")}})
}

private fun RequestStats.info()=runCatching { Json.parseToJsonElement(budgetJson).jsonObject }.getOrNull()
private fun JsonObject.number(key:String)=(get(key) as? JsonPrimitive)?.longOrNull ?: 0L
@Composable
internal fun UsagePanel(stats:Collection<RequestStats>) {
    val prefs=LocalContext.current.getSharedPreferences("reading",Context.MODE_PRIVATE)
    val input=prefs.getString("inputPrice","")?.toDoubleOrNull()
    val output=prefs.getString("outputPrice","")?.toDoubleOrNull()
    val totals=remember(stats) {
        val info=stats.mapNotNull { it.info() }.filter { it.number("in")+it.number("out")>0 }
        Triple(info.size,info.sumOf { it.number("in") }, info.sumOf { it.number("out") })
    }
    Surface(color=MaterialTheme.colorScheme.primaryContainer.copy(alpha=.55f), shape=RoundedCornerShape(16.dp)){
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
            Text("主回复用量 · 含重试及继承记录",style=MaterialTheme.typography.titleMedium)
            Text("已回传 ${totals.first}/${stats.size} 次  ·  输入 ${totals.second}  输出 ${totals.third} tokens", style=MaterialTheme.typography.bodyMedium)
            if(input!=null && output!=null && totals.first>0) Text("按参考价约 ¥%.4f".format((totals.second*input+totals.third*output)/1e6))
            Text("不含语音、校对、规划和记忆整理。分支与原路线可能有重复记录。",style=MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun RequestDetail(stats:RequestStats) {
    val obj=remember(stats) { stats.info() } ?: return
    val trace=obj["trace"] as? JsonObject ?: return
    var visible by remember { mutableStateOf(false) }
    TextButton(onClick={visible=!visible}) {Text(if(visible)"收起" else "查看本轮依据与校对")}
    if(visible) {
        val text=buildString {
            appendLine("模型 "+trace["model"]?.jsonPrimitive?.content.orEmpty())
            appendLine("系统与记忆 ${trace.number("systemChars")} 字符 · 对话 ${trace.number("historyChars")} 字符")
            if(obj.number("in")>0)appendLine("实际输入 ${obj.number("in")} · 输出 ${obj.number("out")} tokens")
            for(k in listOf("pace","plan","personality","ledger","recall")) (trace[k] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }?.let { appendLine(it) }
            append((obj["review"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: "没有记录到校正操作")
        }
        Text(text,style=MaterialTheme.typography.bodyMedium)
    }
}

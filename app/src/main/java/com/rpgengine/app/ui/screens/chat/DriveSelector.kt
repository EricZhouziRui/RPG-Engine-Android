package com.rpgengine.app.ui.screens.chat

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgengine.app.domain.director.Drive
import kotlin.math.*

private val examples=listOf(
    "他顺着你的视线望向窗外，安静地陪你听着雨。",
    "他把窗关小了一点，轻声问你要不要再坐一会儿。",
    "他从窗台取下那封淋湿的信，放到你面前。",
    "他展开那封信，发现落款与失踪者的笔迹一模一样。",
    "他认出了信上的字。门外传来三声敲门声，正是信里约定的暗号。他伸手按住了门锁。"
)

@Composable
private fun Meter(level:Int, color:Color) {
    Canvas(Modifier.size(17.dp,16.dp)) {
        repeat(5) { i ->
            val x=size.width*(i+.5f)/5
            drawLine(color.copy(alpha=if(i<=level)1f else .22f),Offset(x,size.height*.86f),
                Offset(x,size.height*(.62f-.13f*i)),1.8.dp.toPx(),StrokeCap.Round)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DriveSelector(value:Drive, sending:Boolean, choose:(Drive)->Unit) {
    var show by remember { mutableStateOf(false) }
    val colors=MaterialTheme.colorScheme
    Box(Modifier.sizeIn(minHeight=44.dp).clip(CircleShape)
        .clickable {show=true}.semantics {contentDescription="剧情主动性，${value.label}"},
        contentAlignment=Alignment.Center) {
        Row(Modifier.background(colors.primaryContainer.copy(alpha=.75f),CircleShape)
            .padding(horizontal=10.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Meter(value.ordinal,colors.primary)
            Text(value.label,color=colors.primary,style=MaterialTheme.typography.labelLarge,maxLines=1)
        }
    }
    if (!show) return
    val choices=Drive.entries
    var selected by remember {mutableIntStateOf(value.ordinal)}
    val haptic=LocalHapticFeedback.current
    val position by animateFloatAsState(selected.toFloat(),label="主动性刻度")
    fun select(i:Int,commit:Boolean) {
        if(selected!=i) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        selected=i
        if(commit) choose(choices[i])
    }
    ModalBottomSheet(onDismissRequest={show=false},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=colors.surface,dragHandle=null) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal=22.dp).padding(top=10.dp,bottom=24.dp)){
            Box(Modifier.align(Alignment.CenterHorizontally).size(34.dp,4.dp).background(colors.outline,CircleShape))
            Row(Modifier.fillMaxWidth().padding(top=8.dp),verticalAlignment=Alignment.CenterVertically){
                Text("剧情主动性",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                IconButton(onClick={show=false}){Icon(Icons.Outlined.Close,"关闭档位")}
            }
            Text(if(sending)"仅此对话 · 从下一次生成生效" else "仅此对话 · 拖动或轻点调节",
                style=MaterialTheme.typography.labelLarge,color=colors.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            Crossfade(selected,label="主动性示例") { n ->
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(
                    colors.primaryContainer.copy(alpha=.86f),colors.surfaceVariant)),RoundedCornerShape(20.dp))
                    .heightIn(min=164.dp).padding(18.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Meter(n,colors.primary)
                        Text("  "+choices[n].label,fontSize=19.sp,fontWeight=FontWeight.SemiBold,color=colors.primary)
                    }
                    Text(choices[n].description,style=MaterialTheme.typography.bodyMedium)
                    Text("示例 · "+examples[n],style=MaterialTheme.typography.bodyMedium,color=colors.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Canvas(Modifier.fillMaxWidth().height(56.dp).semantics {
                contentDescription="剧情主动性滑杆"
                stateDescription=choices[selected].label
                progressBarRangeInfo=ProgressBarRangeInfo(selected.toFloat(),0f..4f,3)
                setProgress { select(it.roundToInt().coerceIn(0,4),true); true }
            }.pointerInput(Unit){
                awaitEachGesture {
                    val down=awaitFirstDown()
                    down.consume()
                    fun step(x:Float)=(x/size.width*5f-.5f).roundToInt().coerceIn(0,4)
                    val original=selected
                    select(step(down.position.x),false)
                    var completed=false
                    try {
                        while(true){
                            val p=awaitPointerEvent().changes.firstOrNull {it.id==down.id} ?: break
                            if(p.isConsumed) break
                            select(step(p.position.x),!p.pressed)
                            p.consume()
                            if(!p.pressed){completed=true;break}
                        }
                    } finally { if(!completed) selected=original }
                }
            }) {
                val step=size.width/5
                val y=size.height/2
                val x=step*(position+.5f)
                val primary=colors.primary
                drawLine(colors.outline,Offset(step*.5f,y),Offset(step*4.5f,y),4.dp.toPx(), StrokeCap.Round)
                drawLine(primary,Offset(step*.5f,y),Offset(x,y),4.dp.toPx(),StrokeCap.Round)
                repeat(5) { i->drawCircle(if(i<=selected)primary else colors.outline,4.5.dp.toPx(),Offset(step*(i+.5f),y)) }
                val center=Offset(x,y)
                drawCircle(primary.copy(alpha=.12f),19.dp.toPx(),center)
                drawCircle(primary,13.dp.toPx(),center)
                drawCircle(colors.surface,7.dp.toPx(),center)
            }
            Row(Modifier.fillMaxWidth()) {
                choices.forEachIndexed { i,d ->
                    Box(Modifier.weight(1f).heightIn(min=40.dp).clickable {select(i,true)},contentAlignment=Alignment.TopCenter) {
                        Text(d.label,color=if(selected==i) colors.primary else colors.onSurfaceVariant,
                            fontWeight=if(selected==i)FontWeight.Bold else FontWeight.Normal,fontSize=14.sp)
                    }
                }
            }
            Text("所有档位都保留你的选择权和人物设定。高档位可能增加规划和校对请求。",style=MaterialTheme.typography.labelMedium,color=colors.onSurfaceVariant)
        }
    }
}

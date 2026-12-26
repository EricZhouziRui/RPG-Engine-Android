package com.rpgengine.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

data class SearchTarget(val sessionId: String, val term: String, val messageId: String)

@Composable
fun highlightTerm(text: String, term: String) = buildAnnotatedString {
    append(text)
    if (term.isNotEmpty()) {
        var index = text.indexOf(term, ignoreCase = true)
        while (index >= 0) {
            addStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                background = MaterialTheme.colorScheme.primary.copy(alpha = .11f)), index, index + term.length)
            index = text.indexOf(term, index + term.length, ignoreCase = true)
        }
    }
}

@Composable
internal fun MatchBar(term: String, content: String, position: Int, count: Int, step: (Int) -> Unit, close: () -> Unit) {
    val preview = remember(term,content) {
        val index = content.indexOf(term,ignoreCase = true).coerceAtLeast(0)
        (if (index > 8) "…" else "") + content.drop((index-8).coerceAtLeast(0)).take(100).replace('\n',' ')
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(highlightTerm(preview,term), Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium)
        Text("${position + 1}/$count", style = MaterialTheme.typography.labelLarge)
        IconButton(onClick = { step(1) }, enabled = position < count - 1) { Icon(Icons.Outlined.KeyboardArrowUp,"更早一条") }
        IconButton(onClick = { step(-1) }, enabled = position > 0) { Icon(Icons.Outlined.KeyboardArrowDown,"更新一条") }
        IconButton(onClick = close) { Icon(Icons.Outlined.Close,"退出搜索") }
    }
}

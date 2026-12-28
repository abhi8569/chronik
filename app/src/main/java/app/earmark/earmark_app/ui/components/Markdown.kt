package app.earmark.earmark_app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val inlinePattern = Regex(
    """\*\*(.+?)\*\*|`([^`]+)`|\[(\d{1,3}):([0-5]\d)]"""
)

@Composable
fun MarkdownBlocks(
    markdown: String,
    modifier: Modifier = Modifier,
    onTimestampClick: (Long) -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        markdown.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.isBlank() -> Spacer(Modifier.size(4.dp))
                line == "---" || line == "***" -> HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp),
                    color = colors.outlineVariant
                )

                line.startsWith("### ") -> MarkdownInline(
                    text = line.drop(4),
                    style = typography.titleLarge,
                    onTimestampClick = onTimestampClick,
                    modifier = Modifier.padding(top = 10.dp)
                )

                line.startsWith("## ") -> MarkdownInline(
                    text = line.drop(3),
                    style = typography.headlineSmall,
                    onTimestampClick = onTimestampClick,
                    modifier = Modifier.padding(top = 14.dp)
                )

                line.startsWith("# ") -> MarkdownInline(
                    text = line.drop(2),
                    style = typography.headlineMedium,
                    onTimestampClick = onTimestampClick,
                    modifier = Modifier.padding(top = 8.dp)
                )

                line.startsWith("- [ ] ") || line.startsWith("* [ ] ") -> TaskLine(
                    text = line.drop(6),
                    checked = false,
                    onTimestampClick = onTimestampClick
                )

                line.startsWith("- [x] ") || line.startsWith("- [X] ") ||
                    line.startsWith("* [x] ") || line.startsWith("* [X] ") -> TaskLine(
                    text = line.drop(6),
                    checked = true,
                    onTimestampClick = onTimestampClick
                )

                line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ") -> BulletLine(
                    text = line.drop(2),
                    onTimestampClick = onTimestampClick
                )

                Regex("""^\d+\.\s+""").containsMatchIn(line) -> BulletLine(
                    text = line.replaceFirst(Regex("""^\d+\.\s+"""), ""),
                    onTimestampClick = onTimestampClick,
                    numbered = true
                )

                line.startsWith("> ") -> Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceContainerHigh
                ) {
                    MarkdownInline(
                        text = line.drop(2),
                        style = typography.bodyMedium,
                        onTimestampClick = onTimestampClick,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }

                line.startsWith("|") -> MarkdownInline(
                    text = line,
                    style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    onTimestampClick = onTimestampClick
                )

                else -> MarkdownInline(
                    text = line,
                    style = typography.bodyLarge,
                    onTimestampClick = onTimestampClick
                )
            }
        }
    }
}

@Composable
private fun BulletLine(
    text: String,
    onTimestampClick: (Long) -> Unit,
    numbered: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = if (numbered) 9.dp else 11.dp)
                .size(if (numbered) 5.dp else 6.dp)
                .background(MaterialTheme.colorScheme.tertiary, CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        MarkdownInline(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            onTimestampClick = onTimestampClick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TaskLine(
    text: String,
    checked: Boolean,
    onTimestampClick: (Long) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
            contentDescription = if (checked) "Done" else "Open task",
            tint = if (checked) MaterialTheme.colorScheme.tertiary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 3.dp).size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        MarkdownInline(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(
                color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (checked) TextDecoration.LineThrough else null
            ),
            onTimestampClick = onTimestampClick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Suppress("DEPRECATION")
@Composable
private fun MarkdownInline(
    text: String,
    style: TextStyle,
    onTimestampClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.tertiary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val annotated: AnnotatedString = buildAnnotatedString {
        var cursor = 0
        inlinePattern.findAll(text).forEach { match ->
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            if (match.groups[1] != null) {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    append(match.groups[1]!!.value)
                }
            } else if (match.groups[2] != null) {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = (style.fontSize.value * 0.9f).sp,
                        background = codeBg
                    )
                ) {
                    append(match.groups[2]!!.value)
                }
            } else {
                val minutes = match.groups[3]!!.value.toLongOrNull() ?: 0L
                val seconds = match.groups[4]!!.value.toLongOrNull() ?: 0L
                val ms = (minutes * 60 + seconds) * 1000
                val token = "[${match.groups[3]!!.value}:${match.groups[4]!!.value}]"
                pushStringAnnotation("ts", ms.toString())
                withStyle(
                    SpanStyle(
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline
                    )
                ) {
                    append(token)
                }
                pop()
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
    ClickableText(
        text = annotated,
        modifier = modifier,
        style = style.copy(color = style.color.takeIf { it != Color.Unspecified }
            ?: MaterialTheme.colorScheme.onSurface),
        onClick = { offset ->
            annotated.getStringAnnotations("ts", offset, offset)
                .firstOrNull()
                ?.item
                ?.toLongOrNull()
                ?.let(onTimestampClick)
        }
    )
}

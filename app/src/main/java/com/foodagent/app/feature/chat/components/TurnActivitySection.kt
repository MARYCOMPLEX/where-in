package com.foodagent.app.feature.chat.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foodagent.app.core.model.ToolStep
import com.foodagent.app.core.model.ToolStepStatus
import com.foodagent.app.ui.theme.AccentBlue
import com.foodagent.app.ui.theme.AccentOrange
import com.foodagent.app.ui.theme.AccentRed
import com.foodagent.app.ui.theme.CeladonCanvas
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.GlassBorderSubtle
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.LiquidGlassCard
import com.foodagent.app.ui.theme.LiquidGlassTier
import java.util.Locale

@Composable
fun TurnActivitySection(
    tools: List<ToolStep>,
    isStreaming: Boolean,
    modifier: Modifier = Modifier
) {
    if (tools.isEmpty() && !isStreaming) return

    var expanded by remember(isStreaming) { mutableStateOf(isStreaming) }
    val activeStep = tools.lastOrNull {
        it.status == ToolStepStatus.RUNNING || it.status == ToolStepStatus.SPAWNING
    }
    val completedCount = tools.count { it.status == ToolStepStatus.COMPLETED }
    val failedCount = tools.count { it.status == ToolStepStatus.FAILED }

    val elapsedText = remember(tools, isStreaming) {
        val start = tools.minOfOrNull { it.startedAt } ?: return@remember ""
        val end = tools.mapNotNull { it.completedAt }.maxOrNull() ?: return@remember ""
        val sec = ((end - start).coerceAtLeast(100L)) / 1000.0
        if (!isStreaming && sec >= 0.2) String.format(Locale.US, " · 耗时 %.1fs", sec) else ""
    }

    val summaryTitle = when {
        activeStep != null -> activeStep.label
        isStreaming && tools.isEmpty() -> "正在连接 Agent 规划工具路径…"
        isStreaming -> "正在综合核验推理结果…"
        failedCount > 0 -> "已完成 ${tools.size} 步跨源调研（$failedCount 项降级）$elapsedText"
        else -> "已完成 ${tools.size} 步跨源调研$elapsedText"
    }

    val summarySub = remember(tools, isStreaming) {
        if (tools.isEmpty()) {
            "自主调度小红书 · 大众点评 · 携程 · 高德"
        } else {
            val trail = tools.map { step ->
                when (step.kind.lowercase()) {
                    "xhs" -> "小红书真评"
                    "dianping" -> "大众点评档案"
                    "ctrip" -> "携程房评"
                    "geo", "web" -> "高德路网"
                    "read" -> "会话语料"
                    "candidates", "evidence" -> "交叉核验"
                    "write" -> "决策合成"
                    else -> step.label.take(8)
                }
            }.distinct().take(4).joinToString(" → ")
            if (isStreaming) "$trail · $completedCount/${tools.size}" else trail
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
        label = "turn_activity_chevron"
    )

    LiquidGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
        cornerRadius = 18.dp,
        tier = LiquidGlassTier.RegularControl
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = tools.isNotEmpty()) { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isStreaming) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = CeladonPrimary
                        )
                    } else {
                        Icon(
                            imageVector = if (failedCount > 0) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = if (failedCount > 0) AccentOrange else CeladonPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AnimatedContent(
                            targetState = summaryTitle,
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 4 }) togetherWith
                                    (fadeOut(tween(120)) + slideOutVertically(tween(120)) { -it / 4 })
                            },
                            label = "turn_activity_title"
                        ) { titleText ->
                            Text(
                                text = titleText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = summarySub,
                            fontSize = 12.5.sp,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (tools.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = InkMuted,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronRotation)
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded && tools.isNotEmpty(),
                enter = fadeIn(tween(200)) + expandVertically(spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow)),
                exit = fadeOut(tween(150)) + shrinkVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CeladonCanvas.copy(alpha = 0.72f))
                ) {
                    HorizontalDivider(color = GlassBorderSubtle)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        tools.forEach { step ->
                            ToolStepRow(step)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolStepRow(step: ToolStep) {
    val kindColor = when (step.kind.lowercase()) {
        "ctrip" -> AccentBlue
        "geo", "web" -> AccentBlue
        "xhs", "dianping" -> AccentOrange
        "evidence", "candidates" -> CeladonPrimary
        else -> InkSecondary
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            when (step.status) {
                ToolStepStatus.RUNNING, ToolStepStatus.SPAWNING -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.8.dp,
                        color = CeladonPrimary
                    )
                }

                ToolStepStatus.COMPLETED -> {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = kindColor,
                        modifier = Modifier.size(14.dp)
                    )
                }

                ToolStepStatus.FAILED -> {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = AccentRed,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = step.label,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = InkPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (step.result.isNotBlank() && step.error == null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = step.result,
                    fontSize = 12.5.sp,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (step.error != null) {
            Text(
                text = step.error,
                fontSize = 12.5.sp,
                color = AccentRed,
                modifier = Modifier.padding(start = 22.dp)
            )
        }

        if (step.tasks.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(start = 22.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                step.tasks.take(5).forEach { sub ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (sub.done) CeladonPrimary else kindColor)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = sub.title,
                            fontSize = 12.5.sp,
                            color = InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

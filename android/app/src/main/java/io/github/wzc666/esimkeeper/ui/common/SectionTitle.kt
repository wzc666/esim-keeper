package io.github.wzc666.esimkeeper.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import io.github.wzc666.esimkeeper.ui.theme.CockpitColors

/** 分组标题：看板 / 详情 / 设置共用的唯一排版。 */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = CockpitColors.Muted,
        modifier = modifier,
    )
}

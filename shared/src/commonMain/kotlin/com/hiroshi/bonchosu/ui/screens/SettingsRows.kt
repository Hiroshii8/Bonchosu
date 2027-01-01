package com.hiroshi.bonchosu.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hiroshi.bonchosu.ui.components.SectionCard
import com.hiroshi.bonchosu.ui.theme.Brand

/** A card of tappable rows. */
@Composable
fun Group(content: @Composable ColumnScope.() -> Unit) {
    SectionCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), content = content)
}

@Composable
fun Line() = HorizontalDivider(color = Brand.Border)

@Composable
fun NavRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    valueColor: Color = Brand.Muted,
    icon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Brand.Muted)
        }
        if (value != null) Text(value, fontSize = 14.sp, color = valueColor, modifier = Modifier.padding(start = 8.dp))
        Icon(icon, null, tint = Brand.Muted)
    }
}

/** A row that shows or hides what follows it. */
@Composable
fun ExpandRow(title: String, open: Boolean, value: String? = null, onToggle: () -> Unit) {
    NavRow(title, value = value, icon = if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, onClick = onToggle)
}


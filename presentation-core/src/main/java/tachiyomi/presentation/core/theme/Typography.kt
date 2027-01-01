package tachiyomi.presentation.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

val Typography.header: TextStyle
    @Composable
    get() = titleLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp)

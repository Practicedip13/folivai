package eu.kanade.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import mihon.presentation.core.util.isTabletUi
import tachiyomi.presentation.core.components.AdaptiveSheet as AdaptiveSheetImpl

/**
 * Sheet with adaptive position aligned to bottom on small screen, otherwise aligned to center
 * and will not be able to dismissed with swipe gesture.
 *
 * On a tablet, the content is at most 460 dp wide.
 */
@Composable
fun AdaptiveSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    enableImplicitDismiss: Boolean = true,
    content: @Composable () -> Unit,
) {
    AdaptiveSheetImpl(
        isTabletUi = isTabletUi(),
        enableImplicitDismiss = enableImplicitDismiss,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
    ) {
        content()
    }
}

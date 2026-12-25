package eu.kanade.presentation.library.components

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import eu.kanade.presentation.category.visualName
import tachiyomi.domain.category.model.Category
import tachiyomi.presentation.core.components.material.PillTabRow
import tachiyomi.presentation.core.components.material.TabText

@Composable
internal fun LibraryTabs(
    categories: List<Category>,
    pagerState: PagerState,
    getItemCountForCategory: (Category) -> Int?,
    onTabItemClick: (Int) -> Unit,
) {
    PillTabRow(
        count = categories.size,
        selectedIndex = pagerState.currentPage.coerceAtMost(categories.lastIndex),
        onSelect = onTabItemClick,
    ) { index ->
        TabText(
            text = categories[index].visualName,
            badgeCount = getItemCountForCategory(categories[index]),
        )
    }
}

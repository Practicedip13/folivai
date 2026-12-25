package eu.kanade.presentation.manga.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Star
import mihon.icons.materialsymbols.roundedfilled.Star
import mihon.icons.materialsymbols.roundedfilled.StarHalf
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

/**
 * The rating of the user. The star it ends at goes from full to half to none with each tap.
 *
 * @param halfStars null while there is none.
 */
@Composable
fun RatingBar(halfStars: Int?, onRate: (Int?) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = MaterialTheme.padding.medium),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(MR.strings.rating_title),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleSmall,
        )
        Row {
            (1..STARS).forEach { star ->
                IconButton(
                    onClick = { onRate(nextRating(halfStars, star)) },
                    modifier = Modifier.semantics { selected = (halfStars ?: 0) >= star * 2 - 1 },
                ) {
                    Icon(
                        imageVector = when {
                            (halfStars ?: 0) >= star * 2 -> MaterialSymbols.RoundedFilled.Star
                            halfStars == star * 2 - 1 -> MaterialSymbols.RoundedFilled.StarHalf
                            else -> MaterialSymbols.Rounded.Star
                        },
                        contentDescription = pluralStringResource(MR.plurals.rating_stars, star, star),
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }
    }
}

internal fun nextRating(halfStars: Int?, tappedStar: Int): Int? = when (halfStars) {
    tappedStar * 2 -> tappedStar * 2 - 1
    tappedStar * 2 - 1 -> null
    else -> tappedStar * 2
}

private const val STARS = 5

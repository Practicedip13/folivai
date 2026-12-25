package eu.kanade.domain.ui.model

import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR

enum class AppTheme(val titleRes: StringResource) {
    FOLIVAI(MR.strings.app_name),
    BERRY(MR.strings.theme_berry),
    INK(MR.strings.theme_ink),
    MONET(MR.strings.theme_monet),
}

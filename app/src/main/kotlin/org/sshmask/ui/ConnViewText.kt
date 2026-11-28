package org.sshmask.ui

import androidx.annotation.StringRes
import org.sshmask.R
import org.sshmask.core.ConnView

/** Libellé et aide d'un mode d'affichage des connexions (ressources traduites ; le cœur n'a pas accès à `R`). */
@get:StringRes
val ConnView.labelRes: Int
    get() = when (this) {
        ConnView.LIST -> R.string.view_list
        ConnView.DETAILS -> R.string.view_details
        ConnView.TILES -> R.string.view_tiles
        ConnView.ICONS -> R.string.view_icons
        ConnView.SMALL_ICONS -> R.string.view_small
    }

@get:StringRes
val ConnView.hintRes: Int
    get() = when (this) {
        ConnView.LIST -> R.string.view_list_hint
        ConnView.DETAILS -> R.string.view_details_hint
        ConnView.TILES -> R.string.view_tiles_hint
        ConnView.ICONS -> R.string.view_icons_hint
        ConnView.SMALL_ICONS -> R.string.view_small_hint
    }

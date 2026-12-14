package com.junior0310.caramp.ui.view.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.junior0310.caramp.ui.components.GenreGrid
import com.junior0310.caramp.ui.components.LoaderScaffold
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun GenresView(context: ViewContext) {
    val isUpdating by context.core.groove.genre.isUpdating.collectAsState()
    val genreNames by context.core.groove.genre.all.collectAsState()
    val genresCount by context.core.groove.genre.count.collectAsState()

    LoaderScaffold(context, isLoading = isUpdating) {
        GenreGrid(
            context,
            genreNames = genreNames,
            genresCount = genresCount,
        )
    }
}

package com.leafvibe.leafinstagramrecovery

/** Les trois pages principales demandées par Pierre. */
enum class LibraryPage(val label: String) {
    BIBLIOTHEQUE("Bibliothèque"),
    ACCUEIL("Accueil"),
    AJOUTS("Ajouts");

    companion object {
        fun fromName(name: String?): LibraryPage =
            values().firstOrNull { it.name == name } ?: BIBLIOTHEQUE
    }
}

enum class GridDensity(val label: String, val columnDelta: Int) {
    COMPACTE("Compacte", 1),
    NORMALE("Normale", 0),
    GRANDE("Grande", -1);

    companion object {
        fun fromName(name: String?): GridDensity =
            values().firstOrNull { it.name == name } ?: NORMALE
    }
}

enum class FeedOrder(val label: String) {
    RECENTS("Récents d'abord"),
    ANCIENS("Anciens d'abord"),
    ALEATOIRE("Aléatoire"),
    FAVORIS("Favoris d'abord");

    companion object {
        fun fromName(name: String?): FeedOrder =
            values().firstOrNull { it.name == name } ?: RECENTS
    }
}

enum class RotationMode(val label: String) {
    SYSTEME("Suivre le téléphone"),
    PORTRAIT("Portrait"),
    PAYSAGE("Paysage");

    companion object {
        fun fromName(name: String?): RotationMode =
            values().firstOrNull { it.name == name } ?: SYSTEME
    }
}

/**
 * Réglages d'interface réellement appliqués dans les trois pages.
 * Encodage simple en map pour rester testable sans Android.
 */
data class LibraryPreferences(
    val defaultPage: LibraryPage = LibraryPage.BIBLIOTHEQUE,
    val gridDensity: GridDensity = GridDensity.NORMALE,
    val showTileLabels: Boolean = true,
    val showFeedDescription: Boolean = true,
    val feedOrder: FeedOrder = FeedOrder.RECENTS,
    val rotationMode: RotationMode = RotationMode.SYSTEME,
    val autoplayLocalVideos: Boolean = true
) {
    fun toMap(): Map<String, String> = mapOf(
        KEY_DEFAULT_PAGE to defaultPage.name,
        KEY_GRID_DENSITY to gridDensity.name,
        KEY_TILE_LABELS to showTileLabels.toString(),
        KEY_FEED_DESCRIPTION to showFeedDescription.toString(),
        KEY_FEED_ORDER to feedOrder.name,
        KEY_ROTATION to rotationMode.name,
        KEY_AUTOPLAY_LOCAL to autoplayLocalVideos.toString()
    )

    /** Colonnes de grille selon largeur et densité choisie. */
    fun gridColumns(widthDp: Int): Int =
        (LibraryDisplay.gridColumns(widthDp) + gridDensity.columnDelta).coerceIn(2, 12)

    companion object {
        const val KEY_DEFAULT_PAGE = "library_default_page"
        const val KEY_GRID_DENSITY = "library_grid_density"
        const val KEY_TILE_LABELS = "library_tile_labels"
        const val KEY_FEED_DESCRIPTION = "library_feed_description"
        const val KEY_FEED_ORDER = "library_feed_order"
        const val KEY_ROTATION = "library_rotation"
        const val KEY_AUTOPLAY_LOCAL = "library_autoplay_local"

        fun fromMap(values: Map<String, String?>): LibraryPreferences = LibraryPreferences(
            defaultPage = LibraryPage.fromName(values[KEY_DEFAULT_PAGE]),
            gridDensity = GridDensity.fromName(values[KEY_GRID_DENSITY]),
            showTileLabels = values[KEY_TILE_LABELS]?.toBooleanStrictOrNull() ?: true,
            showFeedDescription = values[KEY_FEED_DESCRIPTION]?.toBooleanStrictOrNull() ?: true,
            feedOrder = FeedOrder.fromName(values[KEY_FEED_ORDER]),
            rotationMode = RotationMode.fromName(values[KEY_ROTATION]),
            autoplayLocalVideos = values[KEY_AUTOPLAY_LOCAL]?.toBooleanStrictOrNull() ?: true
        )
    }
}

/** Filtre du flux Accueil : « Tout » ou une catégorie précise. */
object HomeFeedFilter {
    const val ALL = "Tout"

    fun categoryOrNull(selected: String): String? =
        selected.takeIf { it.isNotBlank() && it != ALL }

    fun sortFor(order: FeedOrder): String = when (order) {
        FeedOrder.RECENTS -> "Récents"
        FeedOrder.ANCIENS -> "Anciens"
        FeedOrder.FAVORIS -> "Favoris"
        FeedOrder.ALEATOIRE -> "Récents"
    }
}

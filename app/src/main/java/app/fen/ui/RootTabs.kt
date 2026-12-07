package app.fen.ui

object RootTabs {
    val routes: Set<String> = setOf("bills", "stats")

    fun isRoot(route: String?): Boolean = route in routes

    fun slidesWhenEntering(from: String?, to: String?, isPop: Boolean): Boolean =
        !(isRoot(from) && isRoot(to) && !isPop)
}

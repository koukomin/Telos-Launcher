package de.mm20.launcher2.ui.fit

/** Serialize diary edits made by Fit and its launcher widget in this process. */
internal object FitMealTransactions {
    fun update(
        read: () -> List<LoggedMeal>,
        write: (List<LoggedMeal>) -> Unit,
        change: (List<LoggedMeal>) -> List<LoggedMeal>,
    ): List<LoggedMeal> = synchronized(this) {
        val current = read()
        change(current).also { if (it != current) write(it) }
    }

    fun replace(meals: List<LoggedMeal>, write: (List<LoggedMeal>) -> Unit) = synchronized(this) {
        write(meals)
    }
}

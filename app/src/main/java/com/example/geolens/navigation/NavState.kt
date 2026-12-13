package com.example.geolens.navigation

class NavState private constructor(private val stack: List<Route>) {
    val active: Route get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1
    val selectedTab: Tab get() = (stack.first() as Route.Root).tab

    fun select(tab: Tab): NavState = if (active == Route.Root(tab)) this else start(tab)

    fun open(route: Route): NavState = when {
        route is Route.Root -> select(route.tab)
        active == route -> this
        // Reuse a screen already on the route chain instead of trapping the Back action in a loop.
        route in stack -> NavState(stack.take(stack.indexOf(route) + 1))
        else -> NavState(listOf(stack.first()) + (stack.drop(1) + route).takeLast(MAX_DEPTH - 1))
    }

    fun back(): NavState = if (canGoBack) NavState(stack.dropLast(1)) else this
    fun encode(): List<String> = stack.map(Route::encode)

    companion object {
        private const val MAX_DEPTH = 24
        fun start(tab: Tab = Tab.EXPLORE) = NavState(listOf(Route.Root(tab)))

        fun restore(encoded: List<String>?): NavState {
            val first = encoded?.firstOrNull()?.let(Route::decode) as? Route.Root ?: return start()
            return encoded.drop(1).take(MAX_DEPTH - 1)
                .asSequence().map(Route::decode).takeWhile { it != null && it !is Route.Root }
                .filterNotNull().fold(start(first.tab)) { state, route -> state.open(route) }
        }
    }
}

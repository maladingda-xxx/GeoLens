package com.example.geolens

import android.app.Application

open class GeoLensApplication : Application() {
    val graph: AppGraph by lazy(::createGraph)

    protected open fun createGraph(): AppGraph = AppGraph(this)
}

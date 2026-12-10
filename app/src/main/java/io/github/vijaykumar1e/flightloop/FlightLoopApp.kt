package io.github.vijaykumar1e.flightloop

import android.app.Application
import io.github.vijaykumar1e.flightloop.data.Store
import io.github.vijaykumar1e.flightloop.tracking.Notifications

class FlightLoopApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Notifications.ensureChannel(this)
    }
}

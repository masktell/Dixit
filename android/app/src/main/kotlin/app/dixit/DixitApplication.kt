package app.dixit

import android.app.Application

class DixitApplication : Application() {
    lateinit var controller: DixitController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = DixitController(this)
    }
}

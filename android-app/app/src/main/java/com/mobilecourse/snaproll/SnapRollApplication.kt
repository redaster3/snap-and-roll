package com.mobilecourse.snaproll

import android.app.Application
import com.mobilecourse.snaproll.di.AppContainer

class SnapRollApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

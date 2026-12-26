package com.wanderpop.app

import android.app.Application
import com.wanderpop.app.data.local.WanderPopDatabase
import com.wanderpop.app.data.repo.WanderPopRepository

class WanderPopApp : Application() {
    lateinit var repository: WanderPopRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val db = WanderPopDatabase.build(this)
        repository = WanderPopRepository(db.tripDao(), this)
    }
}

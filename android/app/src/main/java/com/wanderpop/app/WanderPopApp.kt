package com.wanderpop.app

import android.app.Application
import com.amap.api.maps.MapsInitializer
import com.wanderpop.app.data.local.WanderPopDatabase
import com.wanderpop.app.data.repo.WanderPopRepository

class WanderPopApp : Application() {
    lateinit var repository: WanderPopRepository
        private set

    override fun onCreate() {
        super.onCreate()
        // 高德地图 8.1+ 隐私合规初始化（必须在构造任何 MapView 之前调用）
        MapsInitializer.updatePrivacyShow(this, true, true)
        MapsInitializer.updatePrivacyAgree(this, true)

        val db = WanderPopDatabase.build(this)
        repository = WanderPopRepository(db.tripDao(), this)
    }
}

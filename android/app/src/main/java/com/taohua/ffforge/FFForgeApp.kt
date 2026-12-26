package com.taohua.ffforge

import android.app.Application
import com.taohua.ffforge.core.Appearance
import com.taohua.ffforge.core.CompressManager
import com.taohua.ffforge.core.FFForgeAppHost
import com.taohua.ffforge.core.Lang

class FFForgeApp : Application(), FFForgeAppHost {
    override fun onCreate() {
        super.onCreate()
        Lang.load(this)
        Appearance.load(this)
    }

    override val manager: CompressManager by lazy {
        CompressManager(this)
    }
}

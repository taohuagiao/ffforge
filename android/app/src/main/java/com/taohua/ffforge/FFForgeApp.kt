package com.taohua.ffforge

import android.app.Application
import com.taohua.ffforge.core.CompressManager
import com.taohua.ffforge.core.FFForgeAppHost

class FFForgeApp : Application(), FFForgeAppHost {
    override val manager: CompressManager by lazy {
        CompressManager(this)
    }
}

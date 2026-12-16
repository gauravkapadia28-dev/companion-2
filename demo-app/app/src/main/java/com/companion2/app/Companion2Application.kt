package com.companion2.app

import android.app.Application
import com.companion2.app.privatechat.PrivateRuntime

class Companion2Application : Application() {
    val runtime: PrivateRuntime by lazy { PrivateRuntime(this) }
}

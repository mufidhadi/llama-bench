package com.llamabench.bgresearch

import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod

/** Controls the keep-alive foreground service + wake lock from JS. */
class BgServiceModule(rc: ReactApplicationContext) : ReactContextBaseJavaModule(rc) {
    override fun getName(): String = "BgService"

    @ReactMethod
    fun start(promise: Promise) {
        try {
            BgKeepAliveService.start(reactApplicationContext)
            promise.resolve(true)
        } catch (t: Throwable) {
            promise.reject("BG_SERVICE_ERROR", t.message, t)
        }
    }

    @ReactMethod
    fun stop(promise: Promise) {
        try {
            BgKeepAliveService.stop(reactApplicationContext)
            promise.resolve(true)
        } catch (t: Throwable) {
            promise.reject("BG_SERVICE_ERROR", t.message, t)
        }
    }
}

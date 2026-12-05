package com.aicattalk.core.common

import android.app.Activity
import java.lang.ref.WeakReference

/**
 * Holds a weak reference to the current foreground [Activity] so background
 * services (e.g. Play Billing) can launch UI without leaking the Activity.
 * Updated from an ActivityLifecycleCallbacks hook installed in the Application.
 */
object ActivityProvider {
    private var ref: WeakReference<Activity>? = null

    fun set(activity: Activity?) {
        ref = activity?.let { WeakReference(it) }
    }

    fun get(): Activity? = ref?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
}

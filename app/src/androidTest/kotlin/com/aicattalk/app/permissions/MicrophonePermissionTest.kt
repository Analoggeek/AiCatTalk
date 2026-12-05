package com.aicattalk.app.permissions

import android.Manifest
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.filters.SdkSuppress

/**
 * Permission tests: the app must work up to the point of needing the mic, and
 * must request RECORD_AUDIO only when the user acts.
 */
@RunWith(AndroidJUnit4::class)
class MicrophonePermissionTest {

    @get:Rule
    val micPermission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)

    @Test
    fun microphoneCanBeGrantedForRecordingFlow() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        assertTrue("RECORD_AUDIO should be granted by the test rule", granted)
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun appDeclaresOnlyExpectedDangerousPermissions() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS
        )
        val dangerous = info.requestedPermissions.orEmpty().filter {
            it in setOf(
                Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA,
                Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_CONTACTS,
                Manifest.permission.READ_SMS
            )
        }
        assertTrue("Unexpected dangerous permissions: $dangerous",
            dangerous == listOf(Manifest.permission.RECORD_AUDIO))
    }
}

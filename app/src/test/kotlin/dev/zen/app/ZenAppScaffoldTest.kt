package dev.zen.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

@RunWith(AndroidJUnit4::class)
class ZenAppScaffoldTest {
    @Test
    fun applicationId_isDevZenApp_andMinSdkIs34() {
        val app = ApplicationProvider.getApplicationContext<ZenApplication>()

        assertThat(app.packageName).isEqualTo("dev.zen.app")
        assertThat(app.applicationInfo.minSdkVersion).isEqualTo(34)
    }

    @Test
    fun manifest_doesNotDeclareInternetPermission() {
        val app = ApplicationProvider.getApplicationContext<ZenApplication>()
        val packageInfo =
            app.packageManager.getPackageInfo(
                app.packageName,
                PackageManager.GET_PERMISSIONS,
            )
        val permissions = packageInfo.requestedPermissions?.toList().orEmpty()

        assertThat(permissions).doesNotContain(Manifest.permission.INTERNET)
    }

    @Test
    fun mainActivity_launchesCleanly() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        assertThat(activity).isNotNull()
        assertThat(activity.isFinishing).isFalse()
    }
}

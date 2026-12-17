package io.github.tycho991.kombu.stores

import android.Manifest
import android.location.Location
import android.location.LocationManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/** Task 4.1 of store-detection: the position comes from Android's `LocationManager`, only with precise location. */
@RunWith(RobolectricTestRunner::class)
class AndroidLocationSourceTest {
    private val application = RuntimeEnvironment.getApplication()
    private val manager = application.getSystemService(LocationManager::class.java)
    private val source = AndroidLocationSource(application)

    @Test
    fun withoutPreciseLocationNothingIsRead() = runTest {
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(manager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)

        assertFalse(source.precise)
        assertNull(source.current())
    }

    @Test
    fun withoutAnEnabledProviderThereIsNoPosition() = runTest {
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .forEach { shadowOf(manager).setProviderEnabled(it, false) }

        assertTrue(source.precise)
        assertNull(source.current())
    }

    @Test
    fun aKnownPositionIsGiven() = runTest {
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .forEach { shadowOf(manager).setProviderEnabled(it, true) }
        val location = Location(LocationManager.FUSED_PROVIDER).apply {
            latitude = 52.52
            longitude = 13.405
            accuracy = 12f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
        }
        shadowOf(manager).simulateLocation(location)
        ShadowLooper.idleMainLooper()

        val fix = source.current()

        assertEquals(Fix(52.52, 13.405, 12.0), fix)
    }
}

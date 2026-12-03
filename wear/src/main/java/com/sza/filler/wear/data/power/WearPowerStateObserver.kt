package com.sza.filler.wear.data.power

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.sza.filler.wear.ui.common.PowerPolicyLevel
import com.sza.filler.wear.ui.common.WearPowerPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/data/power/WearPowerStateObserver.kt,
// S2536, S3830). Deliberate differences:
// - no Hilt and no Timber (constructed in FillerWearApplication, logs via android.util.Log);
// - standalone Filler exposes background mode selection directly rather than a separate battery-threshold stepper,
//   so low-battery saving uses the standard 15% threshold alongside OS Battery Saver.

private const val LOG_TAG = "WearPowerStateObserver"
private const val PERCENT_SCALE = 100
private const val UNKNOWN_BATTERY_FIELD = -1
internal const val DEFAULT_LOW_BATTERY_THRESHOLD_PERCENT = 15

/**
 * Observes watch battery charge and OS Power Save mode while an Activity is started, publishing the
 * resulting [PowerPolicyLevel] to [WearPowerPolicy] so decorative animations pause under power saving (S2536).
 */
class WearPowerStateObserver(
    private val context: Context,
) : Application.ActivityLifecycleCallbacks {

    private val powerManager = ContextCompat.getSystemService(context, PowerManager::class.java)

    private val mutableLevel = MutableStateFlow(PowerPolicyLevel.NORMAL)
    val level: StateFlow<PowerPolicyLevel> = mutableLevel.asStateFlow()

    @Volatile
    private var chargePercent: Int? = null

    @Volatile
    private var osPowerSaveMode: Boolean = false

    private var startedActivities = 0
    private var registeredReceiver: BroadcastReceiver? = null

    private val recomputation = SerializedRecompute(
        compute = {
            resolveWearPowerPolicyLevel(
                chargePercent = chargePercent,
                osPowerSaveMode = osPowerSaveMode,
                animationsDisabled = false,
            )
        },
        publish = { next ->
            mutableLevel.value = next
            WearPowerPolicy.update(next)
        },
    )

    private fun recompute() = recomputation.run()

    private fun startObserving() {
        if (registeredReceiver != null) return
        val listener = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_BATTERY_CHANGED -> chargePercent = readChargePercent(intent)
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> osPowerSaveMode = readPowerSaveMode()
                }
                recompute()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        val sticky = runCatching {
            ContextCompat.registerReceiver(context, listener, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }.getOrElse { error ->
            Log.w(LOG_TAG, "Could not register power receiver", error)
            null
        }
        registeredReceiver = listener
        chargePercent = sticky?.let(::readChargePercent)
        osPowerSaveMode = readPowerSaveMode()
        recompute()
    }

    private fun stopObserving() {
        val listener = registeredReceiver ?: return
        registeredReceiver = null
        runCatching { context.unregisterReceiver(listener) }.onFailure { error ->
            Log.w(LOG_TAG, "Power receiver was not registered", error)
        }
    }

    private fun readPowerSaveMode(): Boolean =
        runCatching { powerManager?.isPowerSaveMode == true }.getOrDefault(false)

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
        if (startedActivities == 1) startObserving()
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0) stopObserving()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

internal class SerializedRecompute<T>(
    private val compute: () -> T,
    private val publish: (T) -> Unit,
) {
    private val lock = Any()

    fun run() = synchronized(lock) { publish(compute()) }
}

private fun readChargePercent(intent: Intent): Int? = runCatching {
    val rawLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, UNKNOWN_BATTERY_FIELD)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, UNKNOWN_BATTERY_FIELD)
    if (rawLevel < 0 || scale <= 0) null else rawLevel * PERCENT_SCALE / scale
}.getOrNull()

internal fun resolveWearPowerPolicyLevel(
    chargePercent: Int?,
    osPowerSaveMode: Boolean,
    animationsDisabled: Boolean,
    lowBatteryThresholdPercent: Int = DEFAULT_LOW_BATTERY_THRESHOLD_PERCENT,
): PowerPolicyLevel {
    val belowThreshold = chargePercent != null && chargePercent <= lowBatteryThresholdPercent
    return when {
        osPowerSaveMode || belowThreshold -> PowerPolicyLevel.SAVING
        animationsDisabled -> PowerPolicyLevel.REDUCED
        else -> PowerPolicyLevel.NORMAL
    }
}

package com.akshat.dotfiles

import android.app.job.*
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.StatFs
import kotlinx.coroutines.*
import kotlin.math.roundToInt

internal fun redDots(total: Long, free: Long): Int {
    require(total > 0)
    return ((total - free.coerceIn(0, total)) * 20.0 / total).roundToInt()
}

internal object Meter {
    private const val JOB = 20271

    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(JOB) == null) {
            scheduler.schedule(JobInfo.Builder(JOB, ComponentName(context, MeterJob::class.java))
                .setPeriodic(30 * 60_000L).setPersisted(true).build())
        }
    }

    fun refresh(context: Context) {
        runCatching {
            val disk = StatFs(context.filesDir.path)
            val capacity = physicalCapacity(context, disk.totalBytes)
            select(context, redDots(capacity, disk.availableBytes))
        }.onFailure { android.util.Log.w("DotMeter", "Icon refresh unavailable", it) }
    }

    @Synchronized
    fun select(context: Context, dots: Int) {
        require(dots in 0..20)
        val pm = context.packageManager
        // Enable first so interruption can never leave the launcher without an entry.
        for (level in listOf(dots) + (0..20).filter { it != dots }) {
            val component = ComponentName(context.packageName, context.packageName + ".Meter" + level)
            val enabled = when (pm.getComponentEnabledSetting(component)) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> level == 1
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                else -> false
            }
            if (enabled != (level == dots)) {
                val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    else PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            }
        }
    }
}

class MeterJob : JobService() {
    private var task: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        task = CoroutineScope(Dispatchers.Main).launch {
            withContext(Dispatchers.IO) { Meter.refresh(applicationContext) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        task?.cancel()
        return false
    }
}

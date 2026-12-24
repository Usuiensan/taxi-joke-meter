package jp.usuiensan.taxijokemeter.data.location

import android.content.Context

/**
 * Persists an explicit user stop of location measurement (the 終了 action
 * on the location reminder notification, or 計測停止 on the debug screen).
 *
 * Without this, stopping the foreground service was immediately undone:
 * AppShell calls resumeLocation() on every ON_RESUME and
 * ensureMeasurementRunning() when the meter screen is shown, so closing
 * the notification shade (or reopening the app) restarted location updates
 * and Android kept showing the app as using location.
 *
 * The flag is only cleared by an explicit start: 出庫 (DEPART), 実車
 * (begin fare), or 計測開始 on the debug screen. Automatic resume paths
 * must respect it.
 */
internal object MeasurementStopPreference {
    private const val PREFERENCES_NAME = "measurement_control"
    private const val KEY_STOPPED_BY_USER = "stopped_by_user"

    fun isStoppedByUser(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_STOPPED_BY_USER, false)

    fun setStoppedByUser(context: Context, stopped: Boolean) {
        // commit(), not apply(): the stop action is followed by stopSelf(),
        // and the flag must survive even if the process is killed right after.
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_STOPPED_BY_USER, stopped)
            .commit()
    }
}

/** Automatic starts are suppressed after an explicit user stop. */
internal fun shouldStartMeasurement(stoppedByUser: Boolean, explicitStart: Boolean): Boolean =
    explicitStart || !stoppedByUser

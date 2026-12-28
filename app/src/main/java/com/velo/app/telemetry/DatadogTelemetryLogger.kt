package com.velo.app.telemetry

import android.content.Context
import android.os.Build
import android.util.Log
import com.datadog.android.Datadog
import com.datadog.android.DatadogSite
import com.datadog.android.core.configuration.BatchProcessingLevel
import com.datadog.android.core.configuration.BatchSize
import com.datadog.android.core.configuration.Configuration
import com.datadog.android.core.configuration.UploadFrequency
import com.datadog.android.log.Logger
import com.datadog.android.log.Logs
import com.datadog.android.log.LogsConfiguration
import com.datadog.android.privacy.TrackingConsent
import com.velo.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "DatadogTelemetryLogger"
private const val LOGGER_NAME = "velo-telemetry"
private const val MAX_PENDING_EVENTS = 32

private fun createSanitizedThrowable(original: Throwable): Throwable {
    val sanitizedMessage = original.message?.let { TelemetrySanitizer.sanitizeMessage(it) }
    return RuntimeException("${original.javaClass.name}: ${sanitizedMessage.orEmpty()}").apply {
        stackTrace = original.stackTrace
    }
}

/**
 * EU/GDPR-compliant Datadog logging implementation.
 *
 * - Initializes asynchronously on [Dispatchers.IO] to avoid adding latency to cold boot.
 * - Defaults to [DatadogSite.EU1] for EU data residency.
 * - Uses [BatchSize.LARGE], [UploadFrequency.RARE], and [BatchProcessingLevel.LOW] to preserve battery.
 * - Disables network info, logcat mirroring, trace bundling, and RUM bundling.
 * - Sanitizes all messages and attributes via [TelemetrySanitizer] before transmission.
 */
class DatadogTelemetryLogger(
    private val context: Context,
    private val clientToken: String,
    private val env: String,
    private val site: String = "EU1",
    private val scope: CoroutineScope
) : TelemetryLogger {

    private sealed interface PendingEvent {
        data class Entry(
            val level: Int,
            val message: String,
            val throwable: Throwable?,
            val attributes: Map<String, Any>
        ) : PendingEvent
    }

    private val isInitScheduled = AtomicBoolean(false)
    private val pendingLock = Any()
    private val pendingEvents = ArrayDeque<PendingEvent.Entry>()

    @Volatile
    private var logger: Logger? = null

    @Volatile
    private var crashHandlerInstalled = false

    override fun initialize() {
        if (clientToken.isBlank()) return
        if (!isInitScheduled.compareAndSet(false, true)) return

        installUncaughtExceptionHandler()
        scope.launch(Dispatchers.IO) {
            try {
                val appContext = context.applicationContext
                val configuration = Configuration.Builder(
                    clientToken = clientToken,
                    env = env,
                    variant = BuildConfig.BUILD_TYPE
                )
                    .useSite(resolveDatadogSite(site))
                    .setBatchSize(BatchSize.LARGE)
                    .setUploadFrequency(UploadFrequency.RARE)
                    .setBatchProcessingLevel(BatchProcessingLevel.LOW)
                    .build()

                Datadog.initialize(appContext, configuration, TrackingConsent.GRANTED)
                Logs.enable(LogsConfiguration.Builder().build())

                val created = Logger.Builder()
                    .setName(LOGGER_NAME)
                    .setNetworkInfoEnabled(false)
                    .setLogcatLogsEnabled(false)
                    .setBundleWithTraceEnabled(false)
                    .setBundleWithRumEnabled(false)
                    .build()

                created.addTag("app_version", BuildConfig.VERSION_NAME)
                created.addTag("android_api", Build.VERSION.SDK_INT.toString())
                created.addTag("device_manufacturer", Build.MANUFACTURER)
                created.addTag("device_model", Build.MODEL)

                logger = created
                flushPendingEvents(created)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Datadog initialization failed (illegal state)", e)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Datadog initialization failed (invalid configuration)", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "Datadog initialization failed (security exception)", e)
            }
        }
    }

    override fun logColdBoot(metrics: ColdBootTelemetry) {
        val attrs = mapOf(
            "event_type" to "cold_boot",
            "app_on_create_ms" to metrics.appOnCreateMs,
            "time_to_first_frame_ms" to metrics.timeToFirstFrameMs
        )
        emit(Log.INFO, "Cold boot completed", null, attrs)
    }

    override fun logRideCompleted(summary: RideCompletedTelemetry) {
        val attrs = mapOf(
            "event_type" to "ride_completed",
            "duration_seconds" to summary.durationSeconds,
            "distance_meters" to summary.distanceMeters,
            "avg_speed_kmh" to summary.avgSpeedKmh,
            "is_simulator" to summary.isSimulator,
            "had_active_route" to summary.hadActiveRoute,
            "ended_while_paused" to summary.endedWhilePaused,
            "auto_pause_enabled" to summary.autoPauseEnabled,
            "speed_source" to summary.speedSource,
            "connected_sensor_types" to summary.connectedSensorTypes,
            "ble_sensor_count" to summary.bleSensorCount,
            "wear_os_connected" to summary.wearOsConnected,
            "gps_active" to summary.gpsActive,
            "location_point_count" to summary.locationPointCount,
            "speed_sample_count" to summary.speedSampleCount,
            "cadence_sample_count" to summary.cadenceSampleCount,
            "power_sample_count" to summary.powerSampleCount,
            "heart_rate_sample_count" to summary.heartRateSampleCount
        )
        emit(Log.INFO, "Ride completed summary", null, attrs)
    }

    override fun logWarning(component: String, message: String, attributes: Map<String, Any?>) {
        val enriched = attributes + mapOf(
            "event_type" to "warning",
            "component" to component
        )
        emit(Log.WARN, message, null, enriched)
    }

    override fun logError(
        component: String,
        message: String,
        throwable: Throwable?,
        attributes: Map<String, Any?>
    ) {
        val extra = if (throwable != null) {
            mapOf(
                "event_type" to "error",
                "component" to component,
                "error_type" to throwable.javaClass.simpleName
            )
        } else {
            mapOf(
                "event_type" to "error",
                "component" to component
            )
        }
        emit(Log.ERROR, message, throwable, attributes + extra)
    }

    override fun logFatalCrash(threadName: String, throwable: Throwable) {
        val attrs = mapOf(
            "event_type" to "fatal_crash",
            "thread_name" to threadName,
            "error_type" to throwable.javaClass.simpleName
        )
        val sanitizedMsg = TelemetrySanitizer.sanitizeMessage(
            throwable.message ?: "Uncaught exception"
        )
        val currentLogger = logger
        if (currentLogger != null) {
            currentLogger.e(sanitizedMsg, createSanitizedThrowable(throwable), attrs)
        }
    }

    private fun emit(level: Int, message: String, throwable: Throwable?, attributes: Map<String, Any?>) {
        val sanitizedMsg = TelemetrySanitizer.sanitizeMessage(message)
        val sanitizedAttrs = TelemetrySanitizer.sanitizeAttributes(attributes)
        val sanitizedThrowable = throwable?.let { createSanitizedThrowable(it) }
        val activeLogger = logger
        if (activeLogger != null) {
            dispatchToLogger(activeLogger, level, sanitizedMsg, sanitizedThrowable, sanitizedAttrs)
        } else {
            synchronized(pendingLock) {
                if (pendingEvents.size >= MAX_PENDING_EVENTS) {
                    pendingEvents.removeFirst()
                }
                pendingEvents.addLast(
                    PendingEvent.Entry(
                        level = level,
                        message = sanitizedMsg,
                        throwable = sanitizedThrowable,
                        attributes = sanitizedAttrs
                    )
                )
            }
        }
    }

    private fun flushPendingEvents(activeLogger: Logger) {
        val snapshot = synchronized(pendingLock) {
            val copy = pendingEvents.toList()
            pendingEvents.clear()
            copy
        }
        for (entry in snapshot) {
            dispatchToLogger(activeLogger, entry.level, entry.message, entry.throwable, entry.attributes)
        }
    }

    private fun dispatchToLogger(
        activeLogger: Logger,
        level: Int,
        message: String,
        throwable: Throwable?,
        attributes: Map<String, Any>
    ) {
        when (level) {
            Log.WARN -> activeLogger.w(message, throwable, attributes)
            Log.ERROR -> activeLogger.e(message, throwable, attributes)
            else -> activeLogger.i(message, throwable, attributes)
        }
    }

    private fun installUncaughtExceptionHandler() {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                logFatalCrash(thread.name, throwable)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Failed to record fatal crash telemetry", e)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Invalid crash telemetry payload", e)
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    companion object {
        internal fun resolveDatadogSite(siteName: String): DatadogSite {
            return when (siteName.trim().uppercase()) {
                "US1" -> DatadogSite.US1
                "US3" -> DatadogSite.US3
                "US5" -> DatadogSite.US5
                "AP1" -> DatadogSite.AP1
                "AP2" -> DatadogSite.AP2
                "EU1", "" -> DatadogSite.EU1
                else -> DatadogSite.EU1
            }
        }
    }
}

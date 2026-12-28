package com.velo.app.telemetry

/**
 * Abstraction for EU/GDPR-compliant operational telemetry logging.
 */
interface TelemetryLogger {
    fun initialize() {}
    fun logColdBoot(metrics: ColdBootTelemetry)
    fun logRideCompleted(summary: RideCompletedTelemetry)
    fun logWarning(component: String, message: String, attributes: Map<String, Any?> = emptyMap())
    fun logError(
        component: String,
        message: String,
        throwable: Throwable? = null,
        attributes: Map<String, Any?> = emptyMap()
    )
    fun logFatalCrash(threadName: String, throwable: Throwable)
}

object NoOpTelemetryLogger : TelemetryLogger {
    override fun logColdBoot(metrics: ColdBootTelemetry) = Unit
    override fun logRideCompleted(summary: RideCompletedTelemetry) = Unit
    override fun logWarning(component: String, message: String, attributes: Map<String, Any?>) = Unit
    override fun logError(
        component: String,
        message: String,
        throwable: Throwable?,
        attributes: Map<String, Any?>
    ) = Unit
    override fun logFatalCrash(threadName: String, throwable: Throwable) = Unit
}

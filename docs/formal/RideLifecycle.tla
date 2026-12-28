---- MODULE RideLifecycle ----
EXTENDS Naturals

VARIABLES rideStatus, isAutoPaused, wearStatus, completedSaved, trackingActive

vars == <<rideStatus, isAutoPaused, wearStatus, completedSaved, trackingActive>>

Statuses == {"IDLE", "RECORDING", "PAUSED", "FINISHED"}

TypeInvariant ==
    /\ rideStatus \in Statuses
    /\ isAutoPaused \in BOOLEAN
    /\ wearStatus \in Statuses
    /\ completedSaved \in BOOLEAN
    /\ trackingActive \in BOOLEAN

AutoPauseOnlyWhilePaused ==
    isAutoPaused => (rideStatus = "PAUSED")

CompletedSavedOnlyWhenFinished ==
    completedSaved <=> (rideStatus = "FINISHED")

TrackingStoppedWhenIdleOrFinished ==
    (rideStatus \in {"IDLE", "FINISHED"}) => ~trackingActive

WearStatusMatchesRide ==
    wearStatus = rideStatus

Init ==
    /\ rideStatus = "IDLE"
    /\ isAutoPaused = FALSE
    /\ wearStatus = "IDLE"
    /\ completedSaved = FALSE
    /\ trackingActive = FALSE

StartRideFromIdle ==
    /\ rideStatus = "IDLE"
    /\ rideStatus' = "RECORDING"
    /\ isAutoPaused' = FALSE
    /\ wearStatus' = "RECORDING"
    /\ completedSaved' = FALSE
    /\ trackingActive' = TRUE

StartRideWhileRecording ==
    /\ rideStatus = "RECORDING"
    /\ UNCHANGED vars

StartRideFromPaused ==
    /\ rideStatus = "PAUSED"
    /\ rideStatus' = "RECORDING"
    /\ isAutoPaused' = FALSE
    /\ wearStatus' = "RECORDING"
    /\ UNCHANGED <<completedSaved, trackingActive>>

ManualPause ==
    /\ rideStatus = "RECORDING"
    /\ rideStatus' = "PAUSED"
    /\ isAutoPaused' = FALSE
    /\ wearStatus' = "PAUSED"
    /\ UNCHANGED <<completedSaved, trackingActive>>

AutoPause ==
    /\ rideStatus = "RECORDING"
    /\ rideStatus' = "PAUSED"
    /\ isAutoPaused' = TRUE
    /\ wearStatus' = "PAUSED"
    /\ UNCHANGED <<completedSaved, trackingActive>>

ManualResume ==
    /\ rideStatus = "PAUSED"
    /\ rideStatus' = "RECORDING"
    /\ isAutoPaused' = FALSE
    /\ wearStatus' = "RECORDING"
    /\ UNCHANGED <<completedSaved, trackingActive>>

AutoResume ==
    /\ rideStatus = "PAUSED"
    /\ isAutoPaused = TRUE
    /\ rideStatus' = "RECORDING"
    /\ isAutoPaused' = FALSE
    /\ wearStatus' = "RECORDING"
    /\ UNCHANGED <<completedSaved, trackingActive>>

FinishRide ==
    /\ rideStatus \in {"RECORDING", "PAUSED"}
    /\ rideStatus' = "FINISHED"
    /\ isAutoPaused' = FALSE
    /\ wearStatus' = "FINISHED"
    /\ completedSaved' = TRUE
    /\ trackingActive' = FALSE

ResetRide ==
    /\ rideStatus \in {"RECORDING", "PAUSED", "FINISHED"}
    /\ rideStatus' = "IDLE"
    /\ isAutoPaused' = FALSE
    /\ wearStatus' = "IDLE"
    /\ completedSaved' = FALSE
    /\ trackingActive' = FALSE

Next ==
    \/ StartRideFromIdle
    \/ StartRideWhileRecording
    \/ StartRideFromPaused
    \/ ManualPause
    \/ AutoPause
    \/ ManualResume
    \/ AutoResume
    \/ FinishRide
    \/ ResetRide

====

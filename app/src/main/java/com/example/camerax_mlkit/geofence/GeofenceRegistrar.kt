// app/src/main/java/com/example/camerax_mlkit/geofence/GeofenceRegistrar.kt
package com.example.camerax_mlkit.geofence

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

object GeofenceRegistrar {
    private const val TAG = "GeofenceRegistrar"
    private const val GID = "DUKSUNG"
    private const val DUKSUNG_LAT = 37.65326
    private const val DUKSUNG_LNG = 127.0164
    private const val DUKSUNG_RADIUS_METERS = 200f

    @SuppressLint("MissingPermission")
    fun registerDefaultZones(ctx: Context) {
        val app = ctx.applicationContext
        val client: GeofencingClient = LocationServices.getGeofencingClient(app)

        val geofence = Geofence.Builder()
            .setRequestId(GID)
            .setCircularRegion(DUKSUNG_LAT, DUKSUNG_LNG, DUKSUNG_RADIUS_METERS)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(
                Geofence.GEOFENCE_TRANSITION_ENTER or
                        Geofence.GEOFENCE_TRANSITION_DWELL or
                        Geofence.GEOFENCE_TRANSITION_EXIT
            )
            .setLoiteringDelay(10_000) // DWELL 판정 지연
            .build()

        val req = GeofencingRequest.Builder()
            .setInitialTrigger(
                GeofencingRequest.INITIAL_TRIGGER_ENTER or
                        GeofencingRequest.INITIAL_TRIGGER_DWELL
            )
            .addGeofence(geofence)
            .build()

        val pi = PendingIntent.getBroadcast(
            app, 1001,
            Intent(app, GeofenceBroadcastReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        client.addGeofences(req, pi)
            .addOnSuccessListener { Log.d(TAG, "Geofence registered: $GID") }
            .addOnFailureListener { Log.e(TAG, "Geofence register failed", it) }
    }
}


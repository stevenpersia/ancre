package app.bonport.geo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

object Perms {
    fun has(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    fun fine(ctx: Context) = has(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
    fun background(ctx: Context) = Build.VERSION.SDK_INT < 29 || has(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    fun notifications(ctx: Context) = Build.VERSION.SDK_INT < 33 || has(ctx, Manifest.permission.POST_NOTIFICATIONS)
}

object LocationHelper {
    /** Position actuelle (fraîche si possible, sinon la dernière connue). */
    @SuppressLint("MissingPermission")
    suspend fun current(ctx: Context): Location? {
        if (!Perms.fine(ctx) && !Perms.has(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)) return null
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        return try {
            val cts = CancellationTokenSource()
            withTimeoutOrNull(30_000) {
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
            } ?: run {
                cts.cancel()
                client.lastLocation.await()
            }
        } catch (_: Exception) {
            null
        }
    }
}

package com.radarchollos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Reactiva el servicio del radar tras reiniciar el teléfono o actualizar la app,
 * siempre que el usuario lo hubiera dejado activo.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val almacen = Almacen(context)
        if (!almacen.activo) return
        try {
            RadarService.iniciar(context)
        } catch (_: Exception) {
            // En Android 12+ el sistema puede bloquear el arranque en segundo plano en ciertos casos
            almacen.activo = false
            almacen.estado = "Radar detenido tras reinicio (ábrelo para reactivar)"
        }
    }
}

package cl.contasimp.tracker

import android.content.Context

class AppPrefs(context: Context) {
    private val p = context.getSharedPreferences("contasimp_tracker", Context.MODE_PRIVATE)
    var baseUrl: String
        get() = p.getString("base_url", "https://app.contasimp.cl") ?: "https://app.contasimp.cl"
        set(v) = p.edit().putString("base_url", v.trimEnd('/')).apply()
    var token: String
        get() = p.getString("token", "") ?: ""
        set(v) = p.edit().putString("token", v.trim()).apply()
    var trackingEnabled: Boolean
        get() = p.getBoolean("tracking_enabled", false)
        set(v) = p.edit().putBoolean("tracking_enabled", v).apply()
    /** Última ruta de despacho conocida ("id:estado"), para avisar solo cuando cambia. */
    var lastRouteKey: String
        get() = p.getString("last_route_key", "") ?: ""
        set(v) = p.edit().putString("last_route_key", v).apply()
    /** El chofer tiene su ruta en despacho: el GPS sigue activo aunque esté fuera del horario de terreno. */
    var routeInProgress: Boolean
        get() = p.getBoolean("route_in_progress", false)
        set(v) = p.edit().putBoolean("route_in_progress", v).apply()
}

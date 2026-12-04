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
    /** Empresa y usuario ("empresa:usuario") con que ContaSimp vinculó este teléfono al iniciar sesión. */
    var linkKey: String
        get() = p.getString("link_key", "") ?: ""
        set(v) = p.edit().putString("link_key", v).apply()
    /** Identificador fijo de esta instalación (el mismo que usa el GPS). */
    val deviceUuid: String
        get() = p.getString("uuid", null) ?: java.util.UUID.randomUUID().toString().also { p.edit().putString("uuid", it).apply() }
    /** Última ruta de despacho conocida ("id:estado"), para avisar solo cuando cambia. */
    var lastRouteKey: String
        get() = p.getString("last_route_key", "") ?: ""
        set(v) = p.edit().putString("last_route_key", v).apply()
    /** El chofer tiene su ruta en despacho: el GPS sigue activo aunque esté fuera del horario de terreno. */
    var routeInProgress: Boolean
        get() = p.getBoolean("route_in_progress", false)
        set(v) = p.edit().putBoolean("route_in_progress", v).apply()
}

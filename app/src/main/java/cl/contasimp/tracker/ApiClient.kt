package cl.contasimp.tracker

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ApiClient {
    fun post(context: Context, endpoint: String, payload: JSONObject): Boolean {
        val prefs=AppPrefs(context); if(prefs.token.isBlank()) return false
        val conn=(URL(prefs.baseUrl+endpoint).openConnection() as HttpURLConnection)
        return try {
            conn.requestMethod="POST"; conn.connectTimeout=10000; conn.readTimeout=10000; conn.doOutput=true
            conn.setRequestProperty("Authorization", "Bearer ${prefs.token}"); conn.setRequestProperty("Content-Type","application/json; charset=utf-8")
            conn.outputStream.use{it.write(payload.toString().toByteArray(Charsets.UTF_8))}
            val code=conn.responseCode
            if(code==401) forgetToken(prefs)
            code in 200..299
        } catch (_: Exception) { false } finally { conn.disconnect() }
    }

    /** POST que devuelve la respuesta JSON del servidor, o null si no hubo conexión o falló. */
    fun postJson(context: Context, endpoint: String, payload: JSONObject): JSONObject? {
        val prefs=AppPrefs(context); if(prefs.token.isBlank()) return null
        val conn=(URL(prefs.baseUrl+endpoint).openConnection() as HttpURLConnection)
        return try {
            conn.requestMethod="POST"; conn.connectTimeout=10000; conn.readTimeout=10000; conn.doOutput=true
            conn.setRequestProperty("Authorization", "Bearer ${prefs.token}"); conn.setRequestProperty("Content-Type","application/json; charset=utf-8")
            conn.outputStream.use{it.write(payload.toString().toByteArray(Charsets.UTF_8))}
            val code=conn.responseCode
            if(code==401) forgetToken(prefs)
            if(code !in 200..299) null else JSONObject(conn.inputStream.bufferedReader().use{it.readText()})
        } catch (_: Exception) { null } finally { conn.disconnect() }
    }

    /** ContaSimp rechazó el token (regenerado o teléfono dado de baja): se vuelve a vincular al abrir la app con sesión iniciada. */
    private fun forgetToken(prefs: AppPrefs) { prefs.token=""; prefs.linkKey="" }
}

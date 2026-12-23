package cl.contasimp.tracker

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import android.webkit.*
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ContextThemeWrapper
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

private val BAR_COLOR=Color.rgb(12,26,38)

/** Pantalla principal: todo ContaSimp dentro de la app, con cámara, fotos, PDF, GPS y lector de códigos nativo. */
class MainActivity: AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var prefs: AppPrefs
    private val io=Executors.newSingleThreadExecutor()
    private var fileCallback: ValueCallback<Array<Uri>>?=null
    private var photoUri: Uri?=null
    private var pendingGeo: Pair<String,GeolocationPermissions.Callback>?=null

    private val takePicture=registerForActivityResult(ActivityResultContracts.TakePicture()){ ok ->
        fileCallback?.onReceiveValue(if(ok&&photoUri!=null) arrayOf(photoUri!!) else null); fileCallback=null
    }
    private val pickFile=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){ r ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode,r.data)); fileCallback=null
    }
    private val askLocation=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){ _ ->
        pendingGeo?.let{(origin,cb)->cb.invoke(origin,hasLocation(),false)}; pendingGeo=null
    }
    private val askTracking=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){ _ ->
        if(hasLocation()) startTrackingService()
        else Toast.makeText(this,"Sin permiso de ubicación no se registra tu ruta. Puedes darlo en Seguimiento GPS.",Toast.LENGTH_LONG).show()
    }

    private val baseHost get()=Uri.parse(prefs.baseUrl).host?:"app.contasimp.cl"
    private fun isOwn(url:String?)=url!=null&&Uri.parse(url).let{(it.scheme=="https"||it.scheme=="http")&&it.host==baseHost}
    private fun hasLocation()=ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||
        ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs=AppPrefs(this)
        title="ContaSimp"
        web=WebView(this)
        // Desde Android 15 la app ocupa toda la pantalla: barra y página van una bajo la otra, dentro del área visible.
        val bar=Toolbar(ContextThemeWrapper(this,androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark_ActionBar)).apply{ setBackgroundColor(BAR_COLOR); setTitleTextColor(Color.WHITE); popupTheme=androidx.appcompat.R.style.ThemeOverlay_AppCompat_Light }
        val root=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL; setBackgroundColor(BAR_COLOR)
            addView(bar,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,(48*resources.displayMetrics.density).toInt()))
            addView(web,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
        }
        setContentView(root)
        setSupportActionBar(bar)
        fitSystemBars(window,root,lightBackground=false)
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false)
        web.settings.apply {
            javaScriptEnabled=true
            domStorageEnabled=true
            databaseEnabled=true
            setGeolocationEnabled(true)
            mediaPlaybackRequiresUserGesture=false
            allowFileAccess=false
            allowContentAccess=false
            setSupportMultipleWindows(false)
            userAgentString=userAgentString+" ContaSimpApp/"+BuildConfig.VERSION_NAME
        }
        web.addJavascriptInterface(Bridge(),"ContaSimpApp")
        web.webViewClient=object: WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url=request.url.toString()
                if(isOwn(url)) return false
                openExternal(request.url); return true
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if(!request.isForMainFrame) return
                val retry=JSONObject.quote(request.url.toString())
                view.loadDataWithBaseURL(prefs.baseUrl,"<meta name=viewport content='width=device-width'><div style='font:16px sans-serif;padding:24px;color:#183047'><h2>Sin conexión</h2><p>No se pudo abrir ContaSimp. Revisa la señal.</p><p><button style='font-size:16px;padding:12px 18px' onclick='location.href=$retry'>Reintentar</button></p><p><a href='${prefs.baseUrl}/modules/ruta_despacho_chofer.php'>Abrir Mi ruta (funciona sin señal)</a></p></div>","text/html","utf-8",null)
            }
        }
        web.webChromeClient=object: WebChromeClient() {
            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                if(!isOwn(origin)){callback.invoke(origin,false,false);return}
                if(hasLocation()){callback.invoke(origin,true,false);return}
                pendingGeo=origin to callback
                askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null); fileCallback=callback
                val wantsImage=params.acceptTypes.any{it.startsWith("image")}
                return try {
                    if(params.isCaptureEnabled&&wantsImage){
                        val dir=File(cacheDir,"fotos").apply{mkdirs()}
                        val f=File(dir,"entrega_"+System.currentTimeMillis()+".jpg")
                        photoUri=FileProvider.getUriForFile(this@MainActivity,"$packageName.fileprovider",f)
                        takePicture.launch(photoUri!!)
                    } else pickFile.launch(params.createIntent())
                    true
                } catch(_: Exception){ fileCallback=null; false }
            }
        }
        web.setDownloadListener{ url,_,_,mime,_ -> openDocument(url,mime) }
        onBackPressedDispatcher.addCallback(this,object: OnBackPressedCallback(true){
            override fun handleOnBackPressed(){ if(web.canGoBack()) web.goBack() else finish() }
        })
        if(savedInstanceState!=null) web.restoreState(savedInstanceState) else web.loadUrl(startUrl(intent))
        UpdateManager.check(this,false)
        if(intent.getBooleanExtra("install_update",false)) UpdateManager.installIfReady(this)
        if(prefs.trackingEnabled&&prefs.token.isNotBlank()&&hasLocation()) startTrackingService()
    }

    /** Pide los permisos de ubicación (y de avisos) y enciende el GPS laboral y de ruta. */
    private fun enableTracking() {
        val list=mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION)
        if(android.os.Build.VERSION.SDK_INT>=33) list.add(Manifest.permission.POST_NOTIFICATIONS)
        if(list.any{ContextCompat.checkSelfPermission(this,it)!=PackageManager.PERMISSION_GRANTED}) askTracking.launch(list.toTypedArray())
        else startTrackingService()
    }

    private fun startTrackingService() {
        try { ContextCompat.startForegroundService(this,Intent(this,LocationService::class.java)) } catch(_: Exception) {}
    }

    private fun startUrl(i: Intent?): String {
        val path=i?.getStringExtra("open_path")?.takeIf{it.startsWith("/")}?:"/mobile/index.php"
        return prefs.baseUrl+path
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if(intent.hasExtra("open_path")) web.loadUrl(startUrl(intent))
        if(intent.getBooleanExtra("install_update",false)) UpdateManager.installIfReady(this)
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); web.saveState(outState) }
    override fun onResume(){ super.onResume(); web.onResume(); UpdateManager.installIfReady(this) }
    override fun onPause(){ CookieManager.getInstance().flush(); web.onPause(); super.onPause() }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0,1,0,"Inicio"); menu.add(0,2,1,"Mi ruta de despacho"); menu.add(0,3,2,"Recargar")
        menu.add(0,4,3,"Seguimiento GPS"); menu.add(0,5,4,"Buscar actualización")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when(item.itemId){
            1 -> web.loadUrl(prefs.baseUrl+"/mobile/index.php")
            2 -> web.loadUrl(prefs.baseUrl+"/modules/ruta_despacho_chofer.php")
            3 -> web.reload()
            4 -> startActivity(Intent(this,TrackerActivity::class.java))
            5 -> { UpdateManager.check(this,true); Toast.makeText(this,"Buscando actualización…",Toast.LENGTH_SHORT).show() }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun openExternal(uri: Uri) {
        try { startActivity(Intent(Intent.ACTION_VIEW,uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch(_: ActivityNotFoundException){ Toast.makeText(this,"No hay una app para abrir este enlace.",Toast.LENGTH_LONG).show() }
    }

    /** PDF de boleta, factura o guía: se descarga con la sesión de ContaSimp y se abre en el visor del teléfono. */
    private fun openDocument(url: String, mime: String?) {
        if(!isOwn(url)){ openExternal(Uri.parse(url)); return }
        Toast.makeText(this,"Abriendo documento…",Toast.LENGTH_SHORT).show()
        val cookie=CookieManager.getInstance().getCookie(url)
        val ua=web.settings.userAgentString
        io.execute {
            try {
                val conn=URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout=15000; conn.readTimeout=60000
                if(cookie!=null) conn.setRequestProperty("Cookie",cookie)
                conn.setRequestProperty("User-Agent",ua)
                val type=(conn.contentType?:mime?:"application/pdf").substringBefore(';').trim()
                if(conn.responseCode!=200) throw IllegalStateException("HTTP "+conn.responseCode)
                val dir=File(cacheDir,"documentos").apply{mkdirs(); listFiles()?.forEach{ if(System.currentTimeMillis()-it.lastModified()>86_400_000L) it.delete() }}
                val f=File(dir,"documento_"+System.currentTimeMillis()+(if(type=="application/pdf")".pdf" else ""))
                conn.inputStream.use{ input -> f.outputStream().use{ input.copyTo(it) } }
                conn.disconnect()
                val uri=FileProvider.getUriForFile(this,"$packageName.fileprovider",f)
                runOnUiThread {
                    try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                    catch(_: ActivityNotFoundException){ Toast.makeText(this,"Instala un visor de PDF para ver el documento.",Toast.LENGTH_LONG).show() }
                }
            } catch(e: Exception) {
                runOnUiThread { Toast.makeText(this,"No se pudo abrir el documento. Revisa la señal.",Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun js(code: String)=runOnUiThread{ web.evaluateJavascript(code,null) }

    /** Funciones que la web de ContaSimp puede usar dentro de la app (solo en páginas del propio servidor). */
    inner class Bridge {
        @JavascriptInterface fun version(): String=BuildConfig.VERSION_NAME
        @JavascriptInterface fun trackingEnabled(): Boolean=prefs.trackingEnabled&&prefs.token.isNotBlank()
        /** "empresa:usuario" ya vinculado, o vacío si el teléfono aún no tiene token. */
        @JavascriptInterface fun linkKey(): String=if(prefs.token.isBlank()) "" else prefs.linkKey
        @JavascriptInterface fun deviceInfo(): String=JSONObject().put("uuid",prefs.deviceUuid).put("modelo",android.os.Build.MANUFACTURER+" "+android.os.Build.MODEL).toString()
        /** ContaSimp entrega el token del teléfono al iniciar sesión: ya no hay que escribirlo a mano. */
        @JavascriptInterface fun setDeviceToken(token: String, key: String) {
            runOnUiThread {
                if(!isOwn(web.url)||!token.startsWith("ct_")||token.length<20) return@runOnUiThread
                prefs.token=token; prefs.linkKey=key; prefs.trackingEnabled=true
                enableTracking()
            }
        }
        @JavascriptInterface fun scan() {
            runOnUiThread {
                if(!isOwn(web.url)) return@runOnUiThread
                val options=GmsBarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_CODE_128,Barcode.FORMAT_CODE_39,Barcode.FORMAT_EAN_13,Barcode.FORMAT_EAN_8,Barcode.FORMAT_QR_CODE)
                    .enableAutoZoom()
                    .build()
                GmsBarcodeScanning.getClient(this@MainActivity,options).startScan()
                    .addOnSuccessListener{ b -> js("window.__csNativeScanResult&&__csNativeScanResult("+JSONObject.quote(b.rawValue?:"")+",null)") }
                    .addOnCanceledListener{ js("window.__csNativeScanResult&&__csNativeScanResult(null,'Lectura cancelada.')") }
                    .addOnFailureListener{ e -> js("window.__csNativeScanResult&&__csNativeScanResult(null,"+JSONObject.quote("No se pudo abrir el lector: "+(e.message?:""))+")") }
            }
        }
    }
}

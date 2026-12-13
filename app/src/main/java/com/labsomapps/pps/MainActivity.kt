package com.labsomapps.pps

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.view.View
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var progres: ProgressBar
    private lateinit var offline: View

    private var halamanTertunda: String? = null
    private var halamanSiap = false
    private var waktuKembaliTerakhir = 0L
    private var callbackBerkas: ValueCallback<Array<Uri>>? = null
    private var webCetak: WebView? = null

    private val hostAplikasi = setOf(
        "labsomapps.github.io", "script.google.com", "script.googleusercontent.com"
    )

    // pemilih berkas untuk <input type="file"> (unggah soal, impor Excel, foto)
    private val pilihBerkas = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { hasil ->
        val cb = callbackBerkas
        callbackBerkas = null
        if (cb == null) return@registerForActivityResult
        val data = hasil.data
        if (hasil.resultCode != RESULT_OK || data == null) { cb.onReceiveValue(null); return@registerForActivityResult }
        val daftar = mutableListOf<Uri>()
        val klip = data.clipData
        if (klip != null) for (i in 0 until klip.itemCount) daftar.add(klip.getItemAt(i).uri)
        else data.data?.let { daftar.add(it) }
        cb.onReceiveValue(if (daftar.isEmpty()) null else daftar.toTypedArray())
    }
    private val izinNotifikasi = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val izinPenyimpanan = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        web = findViewById(R.id.web)
        progres = findViewById(R.id.progres)
        offline = findViewById(R.id.offline)
        findViewById<Button>(R.id.tombolMuatUlang).setOnClickListener {
            offline.visibility = View.GONE
            if (web.url.isNullOrEmpty()) web.loadUrl(BuildConfig.WEB_URL) else web.reload()
        }

        Notifikasi.siapkanKanal(this)
        aturWebView()
        halamanTertunda = intent?.getStringExtra(Notifikasi.EKSTRA_BUKA)

        if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) {
            web.loadUrl(BuildConfig.WEB_URL)
        }

        // Tombol KEMBALI: mundur di dalam aplikasi, bukan langsung keluar
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = tombolKembali()
        })

        mintaIzinNotifikasi()
        if (Penyimpanan.token(this).isNotEmpty()) Penjadwal.jadwalkan(this)
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun aturWebView() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = 100
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = "$userAgentString LabsomaPPS-Android/${BuildConfig.VERSION_NAME}"
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.addJavascriptInterface(JembatanWeb(this), "LabsomaAndroid")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                if (bolehDiDalam(uri)) return false
                bukaDiLuar(uri.toString())
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                halamanSiap = false
                progres.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String?) {
                progres.visibility = View.GONE
                halamanSiap = true
                bukaHalamanTertunda()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) offline.visibility = View.VISIBLE
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progres.progress = newProgress
                progres.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                callbackBerkas?.onReceiveValue(null)
                callbackBerkas = filePathCallback
                return try {
                    val i = fileChooserParams.createIntent()
                    if (fileChooserParams.mode == FileChooserParams.MODE_OPEN_MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    pilihBerkas.launch(i)
                    true
                } catch (e: ActivityNotFoundException) {
                    callbackBerkas = null
                    Toast.makeText(this@MainActivity, "Tidak ada aplikasi pemilih berkas.", Toast.LENGTH_SHORT).show()
                    false
                }
            }
        }

        web.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            unduh(url, userAgent, contentDisposition, mimeType)
        }
    }

    // ---------------- NAVIGASI ----------------
    private fun bolehDiDalam(uri: Uri): Boolean {
        val skema = (uri.scheme ?: "").lowercase()
        if (skema in setOf("about", "blob", "data", "javascript")) return true
        if (skema != "https") return false
        return (uri.host ?: "").lowercase() in hostAplikasi
    }

    fun bukaDiLuar(url: String) {
        if (url.isBlank()) return
        try {
            val intent = if (url.startsWith("intent:")) {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                }
            } else Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
        } catch (e: Exception) {
            val cadangan = runCatching { Intent.parseUri(url, Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url") }.getOrNull()
            if (!cadangan.isNullOrBlank()) runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(cadangan))) }
            else Toast.makeText(this, "Tidak ada aplikasi untuk membuka tautan ini.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun tombolKembali() {
        if (offline.visibility == View.VISIBLE) { finish(); return }
        val js = "(function(){try{return (window.labsomaKembali&&window.labsomaKembali())?'1':'0'}catch(e){return '0'}})()"
        web.evaluateJavascript(js) { hasil ->
            if (hasil != null && hasil.contains("1")) return@evaluateJavascript
            // halaman di luar aplikasi Labsoma (mis. tautan Google) -> mundur biasa
            val url = web.url ?: ""
            if (!url.startsWith(BuildConfig.WEB_URL) && web.canGoBack()) { web.goBack(); return@evaluateJavascript }
            val kini = System.currentTimeMillis()
            if (kini - waktuKembaliTerakhir < 2000) {
                finish()
            } else {
                waktuKembaliTerakhir = kini
                Toast.makeText(this, R.string.tekan_lagi_keluar, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(Notifikasi.EKSTRA_BUKA)?.let {
            halamanTertunda = it
            if (halamanSiap) bukaHalamanTertunda()
        }
    }

    /** buka halaman dari notifikasi yang diketuk (setelah aplikasi web siap) */
    private fun bukaHalamanTertunda() {
        val h = halamanTertunda ?: return
        halamanTertunda = null
        if (!Regex("^[A-Za-z0-9]{1,40}$").matches(h)) return
        web.evaluateJavascript("window.labsomaBuka&&window.labsomaBuka(${JSONObject.quote(h)})", null)
    }

    // ---------------- TEMA ----------------
    fun aturTema(terang: Boolean) {
        val warna = ContextCompat.getColor(this, if (terang) R.color.latar_terang else R.color.latar_gelap)
        window.statusBarColor = warna
        window.navigationBarColor = warna
        findViewById<View>(R.id.akar).setBackgroundColor(warna)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = terang
            isAppearanceLightNavigationBars = terang
        }
    }

    // ---------------- UNDUH ----------------
    private fun unduh(url: String, userAgent: String?, contentDisposition: String?, mimeType: String?) {
        val nama = URLUtil.guessFileName(url, contentDisposition, mimeType)
        when {
            url.startsWith("blob:") -> {
                // berkas buatan halaman (blob): diambil oleh halaman lalu dikirim lewat jembatan
                val js = "(function(){fetch(${JSONObject.quote(url)}).then(function(r){return r.blob()}).then(function(b){" +
                    "var f=new FileReader();f.onload=function(){var d=String(f.result);" +
                    "LabsomaAndroid.simpanBerkas(d.slice(d.indexOf(',')+1),${JSONObject.quote(nama)},b.type||'')};f.readAsDataURL(b)})})()"
                web.evaluateJavascript(js, null)
            }
            url.startsWith("data:") -> {
                try {
                    val koma = url.indexOf(',')
                    val kepala = url.substring(5, koma)
                    val isi = url.substring(koma + 1)
                    val data = if (kepala.contains(";base64")) Base64.decode(isi, Base64.DEFAULT) else Uri.decode(isi).toByteArray()
                    val jenis = kepala.substringBefore(';').ifBlank { mimeType ?: "" }
                    val uri = SimpanBerkas.simpan(this, data, nama, jenis)
                    Notifikasi.berkasTersimpan(this, nama, uri, jenis.ifBlank { SimpanBerkas.tebakMime(nama) })
                    Toast.makeText(this, "Tersimpan di Download/Labsoma: $nama", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Gagal menyimpan: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            else -> {
                try {
                    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P && !izinSimpanAda()) {
                        mintaIzinPenyimpanan()
                        Toast.makeText(this, "Izinkan penyimpanan, lalu ketuk unduh sekali lagi.", Toast.LENGTH_LONG).show()
                        return
                    }
                    val req = android.app.DownloadManager.Request(Uri.parse(url)).apply {
                        setTitle(nama)
                        setMimeType(mimeType)
                        addRequestHeader("User-Agent", userAgent ?: "")
                        CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                        setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Labsoma/$nama")
                    }
                    (getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager).enqueue(req)
                    Toast.makeText(this, "Mengunduh $nama…", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    bukaDiLuar(url)
                }
            }
        }
    }

    private fun izinSimpanAda() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun mintaIzinPenyimpanan() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P && !izinSimpanAda()) {
            izinPenyimpanan.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    private fun mintaIzinNotifikasi() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            izinNotifikasi.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // ---------------- CETAK ----------------
    fun cetak(html: String, judul: String) {
        if (html.isBlank()) return
        val nama = judul.ifBlank { "Labsoma" }
        val w = WebView(this)
        webCetak = w
        w.settings.javaScriptEnabled = false
        var sudah = false
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                if (sudah) return
                sudah = true
                val pm = getSystemService(Context.PRINT_SERVICE) as PrintManager
                pm.print(nama, view.createPrintDocumentAdapter(nama),
                    PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
            }
        }
        w.loadDataWithBaseURL(BuildConfig.WEB_URL, html, "text/html", "UTF-8", null)
    }

    // ---------------- SIKLUS HIDUP ----------------
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        webCetak?.destroy()
        webCetak = null
        web.destroy()
        super.onDestroy()
    }
}

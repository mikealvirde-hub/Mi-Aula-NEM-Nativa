package mx.miaulanem.app

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.webkit.WebViewAssetLoader

class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var archivo: ValueCallback<Array<Uri>>? = null

    private val selector = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        archivo?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        archivo = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.databaseEnabled = true
        web.settings.allowFileAccess = false

        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.host == "appassets.androidplatform.net") return false
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                    .onFailure { aviso("No hay navegador disponible") }
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                archivo?.onReceiveValue(null)
                archivo = callback
                selector.launch(arrayOf("application/json", "application/octet-stream", "text/*"))
                return true
            }
        }
        web.addJavascriptInterface(Puente(), "AndroidApp")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript(
                    "(function(){var m=document.querySelector('.modal-backdrop.open');" +
                        "if(m){m.classList.remove('open');return true}return false})()"
                ) { if (it != "true") finish() }
            }
        })
        crearCarpeta()
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    private fun aviso(texto: String) = Toast.makeText(this, texto, Toast.LENGTH_LONG).show()

    private val carpeta = Environment.DIRECTORY_DOWNLOADS + "/Documentos Mi Aula"

    private fun escribir(nombre: String, tipo: String, contenido: ByteArray) {
        val datos = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nombre)
            put(MediaStore.MediaColumns.MIME_TYPE, tipo)
            put(MediaStore.MediaColumns.RELATIVE_PATH, carpeta)
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, datos)!!
        contentResolver.openOutputStream(uri)!!.use { it.write(contenido) }
    }

    // Android crea la carpeta al guardar el primer archivo dentro de ella
    private fun crearCarpeta(): Boolean = runCatching {
        val nombre = "LEEME - Mi Aula.txt"
        val existe = contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID),
            MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
            arrayOf(nombre, "$carpeta/"),
            null
        )?.use { it.count > 0 } ?: false
        if (!existe) {
            escribir(nombre, "text/plain", "Aqui se guardan los PDF y respaldos de Mi Aula NEM.".toByteArray())
        }
    }.isSuccess

    inner class Puente {
        @JavascriptInterface
        fun createFolder(): Boolean = crearCarpeta()

        @JavascriptInterface
        fun saveFile(nombre: String, tipo: String, base64: String) {
            val ok = runCatching {
                escribir(nombre, tipo, Base64.decode(base64, Base64.DEFAULT))
            }.isSuccess
            runOnUiThread { aviso(if (ok) "Guardado en Descargas/Documentos Mi Aula" else "No se pudo guardar") }
        }

        @JavascriptInterface
        fun print() {
            runOnUiThread {
                val gestor = getSystemService(PRINT_SERVICE) as PrintManager
                val atributos = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.NA_LETTER).build()
                gestor.print("Mi Aula NEM", web.createPrintDocumentAdapter("Mi Aula NEM"), atributos)
            }
        }
    }
}

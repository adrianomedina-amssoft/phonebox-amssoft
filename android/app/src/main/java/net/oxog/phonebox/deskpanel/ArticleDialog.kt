package net.oxog.phonebox.deskpanel

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

/** Publisher pages use their own WebView, outside the panel's bridge and agent proxy. */
internal class ArticleDialog(
    private val activity: Activity,
    private val lookupAddress: () -> String?,
    onClosed: () -> Unit,
) : Dialog(activity) {
    private val status = TextView(activity).apply { setPadding(16, 12, 16, 12); setTextColor(0xff202124.toInt()) }
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable {
        if (loading) {
            status.text = "O site ainda est\u00e1 carregando."
            status.visibility = View.VISIBLE
            retry.visibility = View.VISIBLE
        }
    }
    private var attempt = 0
    private var loading = false
    private var page: WebView? = null
    private val content = LinearLayout(activity)
    private var url: String? = null
    private var failed = false
    private val browser = Button(activity).apply {
        text = "Abrir no navegador"
        visibility = View.GONE
        setOnClickListener {
            url?.let {
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }
                    .onFailure { Toast.makeText(activity, "Nenhum navegador disponível.", Toast.LENGTH_SHORT).show() }
            }
        }
    }
    private val retry = Button(activity).apply {
        text = "Tentar novamente"
        visibility = View.GONE
        setOnClickListener { load() }
    }
    private fun createPage() = WebView(activity).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame || publisher(request.url)) return false
                if (view === page && loading)
                    showError("O site redirecionou para um endereço indisponível no pop-up.")
                return true
            }

            override fun onPageCommitVisible(view: WebView, address: String) {
                if (view === page && !failed && publisher(Uri.parse(address))) finishLoading()
            }

            override fun onPageFinished(view: WebView, address: String) {
                if (view !== page || failed || !loading || !publisher(Uri.parse(address))) return
                if (view.title.isNullOrBlank()) { showError(); return }
                finishLoading()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (view === page && request.isForMainFrame) showError()
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                if (view === page && (error.url == url || error.url == view.url)) showError()
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                if (view === page && request.isForMainFrame) showError()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (view === page) {
                    disposePage(stop = false)
                    showError()
                }
                return true
            }
        }
    }

    init {
        val header = LinearLayout(activity).apply {
            addView(Button(activity).apply {
                text = "Fechar"
                setOnClickListener { dismiss() }
            })
            addView(retry)
            addView(browser)
        }
        setContentView(content.apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xfffafafa.toInt())
            addView(header)
            addView(status)
        })
        setOnDismissListener {
            invalidateLoad()
            disposePage()
            onClosed()
        }
    }

    override fun show() {
        super.show()
        val metrics = activity.resources.displayMetrics
        window?.setLayout((metrics.widthPixels * .94).toInt(), (metrics.heightPixels * .92).toInt())
        load()
    }

    private fun load() {
        invalidateLoad()
        disposePage()
        url = null
        browser.visibility = View.GONE
        val view = createPage()
        page = view
        content.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        failed = false
        val current = ++attempt
        beginLoading()
        Thread {
            val address = runCatching(lookupAddress).getOrNull()?.takeIf { publisher(Uri.parse(it)) }
            handler.post {
                if (!isShowing || current != attempt || page !== view) return@post
                if (address == null) showError() else {
                    url = address
                    browser.visibility = View.VISIBLE
                    view.loadUrl(address)
                }
            }
        }.start()
    }

    private fun beginLoading() {
        loading = true
        status.text = "Carregando matéria…"
        status.visibility = View.VISIBLE
        retry.visibility = View.GONE
        handler.postDelayed(timeout, 20_000)
    }

    private fun finishLoading() {
        loading = false
        handler.removeCallbacks(timeout)
        status.visibility = View.GONE
        retry.visibility = View.GONE
    }

    private fun invalidateLoad() {
        attempt++
        finishLoading()
    }

    private fun disposePage(stop: Boolean = true) {
        val view = page ?: return
        page = null
        content.removeView(view)
        if (stop) view.stopLoading()
        view.destroy()
    }

    private fun showError(message: String = "Não foi possível abrir a matéria.") {
        if (failed) return
        failed = true
        invalidateLoad()
        page?.visibility = View.INVISIBLE
        page?.stopLoading()
        status.text = message
        status.visibility = View.VISIBLE
        retry.visibility = View.VISIBLE
    }

    companion object {
        private val hosts = setOf("agenciabrasil.ebc.com.br", "tecnoblog.net", "cert.br",
            "cursos.cert.br", "cartilha.cert.br", "forum.cert.br")

        private fun publisher(uri: Uri): Boolean =
            uri.scheme == "https" && uri.userInfo == null && (uri.port == -1 || uri.port == 443) && uri.host in hosts
    }
}

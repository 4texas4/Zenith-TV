package com.texas.tv

import android.annotation.SuppressLint
import android.net.http.SslError
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.*
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import com.texas.tv.databinding.ActivityPlayerBinding

class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private val uiHandler = Handler(Looper.getMainLooper())

    private val hideBackRunnable  = Runnable { binding.btnPlayerBack.visibility  = View.GONE }
    private val hideSkipBRunnable = Runnable { binding.skipBackOverlay.visibility = View.GONE }
    private val hideSkipFRunnable = Runnable { binding.skipFwdOverlay.visibility  = View.GONE }

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var skipDirection  = 0
    private var skipHoldStart  = 0L

    // Fires every SKIP_REPEAT_MS while held; seconds skipped ramps from min→max
    private val skipTickRunnable = object : Runnable {
        override fun run() {
            if (skipDirection == 0) return
            val heldMs = System.currentTimeMillis() - skipHoldStart
            // Ramp: 10s at start, up to 60s after SKIP_RAMP_DURATION_MS of holding
            val progress = (heldMs.toFloat() / SKIP_RAMP_DURATION_MS).coerceIn(0f, 1f)
            val seconds = (SKIP_SEC_MIN + (SKIP_SEC_MAX - SKIP_SEC_MIN) * progress).toInt()
            fireSkip(skipDirection * seconds)
            uiHandler.postDelayed(this, SKIP_REPEAT_MS)
        }
    }

    companion object {
        private const val TV_UA = "Mozilla/5.0 (Linux; Android 10; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private const val SKIP_RAMP_DURATION_MS = 5000L  // ramp from min→max over 5s of holding
        private const val SKIP_REPEAT_MS        =  600L  // fire every 600ms while held
        private const val SKIP_SEC_MIN          =   10   // seconds on first repeat
        private const val SKIP_SEC_MAX          =   60   // seconds at peak hold
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        makeFullscreen()
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupWebView()
        val url = intent.getStringExtra("url") ?: "https://zenith-movies.vercel.app/?id=123"
        binding.playerWebView.loadUrl(url)
        binding.btnPlayerBack.setOnClickListener { handleBack() }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopSkipRamp()
        binding.playerWebView.destroy()
    }

    private fun makeFullscreen() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val wv = binding.playerWebView
        wv.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            mediaPlaybackRequiresUserGesture = false; userAgentString = TV_UA
            loadWithOverviewMode = true; useWideViewPort = true
            builtInZoomControls = false; displayZoomControls = false
            setSupportZoom(false); cacheMode = WebSettings.LOAD_DEFAULT
        }
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) { injectJs(view) }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) view.loadData(errorHtml(error.description.toString()), "text/html", "UTF-8")
            }
            @SuppressLint("WebViewClientOnReceivedSslError")
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) { handler.proceed() }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) { onHideCustomView(); return }
                customView = view; customViewCallback = callback
                binding.fullscreenContainer.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                binding.fullscreenContainer.visibility = View.VISIBLE
                binding.playerWebView.visibility = View.GONE
                makeFullscreen()
            }
            override fun onHideCustomView() {
                binding.fullscreenContainer.removeView(customView)
                binding.fullscreenContainer.visibility = View.GONE
                binding.playerWebView.visibility = View.VISIBLE
                customView = null; customViewCallback?.onCustomViewHidden(); customViewCallback = null
                makeFullscreen()
            }
            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                callback.invoke(origin, false, false)
            }
        }
        wv.requestFocus()
    }

    private fun injectJs(view: WebView) {
        val js = "(function(){" +
            "if(window.__zenithInjected)return;window.__zenithInjected=true;" +
            "var s=document.createElement('style');" +
            "s.textContent=':focus{outline:3px solid #4A9EFF!important;outline-offset:2px!important;}html{scroll-behavior:smooth;}';" +
            "document.head&&document.head.appendChild(s);" +
            "window.__zenithSkip=function(sec){" +
            "var v=document.querySelector('video');" +
            "if(v){v.currentTime=Math.max(0,v.currentTime+sec);return true;}" +
            "var frames=document.querySelectorAll('iframe');" +
            "for(var i=0;i<frames.length;i++){try{var iv=frames[i].contentDocument.querySelector('video');if(iv){iv.currentTime=Math.max(0,iv.currentTime+sec);return true;}}catch(e){}}" +
            "return false;};" +
            "var SEL='a[href],button,input,select,[tabindex]:not([tabindex=\"-1\"]),[role=\"button\"]';" +
            "function focusFirst(){var el=document.querySelector('[class*=\"play\"],[class*=\"hero\"] button')||document.querySelector(SEL);if(el){el.focus();el.scrollIntoView({behavior:'smooth',block:'center'});}}" +
            "setTimeout(focusFirst,600);" +
            "function nav(dir){var f=document.activeElement;if(!f||f===document.body){focusFirst();return;}" +
            "var fc={x:f.getBoundingClientRect().left+f.getBoundingClientRect().width/2,y:f.getBoundingClientRect().top+f.getBoundingClientRect().height/2};" +
            "var best=null,bestD=Infinity;" +
            "document.querySelectorAll(SEL).forEach(function(el){if(el===f)return;var r=el.getBoundingClientRect();if(!r.width||!r.height)return;" +
            "var c={x:r.left+r.width/2,y:r.top+r.height/2};" +
            "var ok=(dir==='up'&&c.y<fc.y-5)||(dir==='down'&&c.y>fc.y+5)||(dir==='left'&&c.x<fc.x-5)||(dir==='right'&&c.x>fc.x+5);" +
            "if(!ok)return;var d=Math.hypot(c.x-fc.x,c.y-fc.y);if(d<bestD){bestD=d;best=el;}});" +
            "if(best){best.focus();best.scrollIntoView({behavior:'smooth',block:'nearest'});}" +
            "}" +
            "document.addEventListener('keydown',function(e){" +
            "if(e.keyCode===38){nav('up');e.preventDefault();}" +
            "else if(e.keyCode===40){nav('down');e.preventDefault();}" +
            "else if(e.keyCode===13&&document.activeElement&&document.activeElement!==document.body){document.activeElement.click();}" +
            "},true);" +
            "var lastUrl=location.href;" +
            "new MutationObserver(function(){if(location.href!==lastUrl){lastUrl=location.href;setTimeout(focusFirst,500);}}).observe(document.body,{childList:true,subtree:true});" +
            "})();"
        view.evaluateJavascript(js, null)
    }

    private fun togglePlayPause() {
        val js = "(function(){" +
            "var v=document.querySelector('video');" +
            "if(!v){var frames=document.querySelectorAll('iframe');" +
            "for(var i=0;i<frames.length;i++){try{var fv=frames[i].contentDocument.querySelector('video');if(fv){v=fv;break;}}catch(e){}}" +
            "}" +
            "if(v){if(v.paused){v.play();}else{v.pause();}}" +
            "})();"
        binding.playerWebView.evaluateJavascript(js, null)
    }

    private fun fireSkip(seconds: Int) {
        binding.playerWebView.evaluateJavascript("window.__zenithSkip&&window.__zenithSkip($seconds);", null)
        if (seconds < 0) {
            uiHandler.removeCallbacks(hideSkipBRunnable)
            binding.skipBackOverlay.visibility = View.VISIBLE
            uiHandler.postDelayed(hideSkipBRunnable, 600)
        } else {
            uiHandler.removeCallbacks(hideSkipFRunnable)
            binding.skipFwdOverlay.visibility = View.VISIBLE
            uiHandler.postDelayed(hideSkipFRunnable, 600)
        }
    }

    private fun startSkipRamp(direction: Int) {
        if (skipDirection == direction) return
        stopSkipRamp()
        skipDirection = direction
        skipHoldStart = System.currentTimeMillis()
        fireSkip(direction * 10) // immediate first skip
        uiHandler.postDelayed(skipTickRunnable, SKIP_REPEAT_MS)
    }

    private fun stopSkipRamp() {
        skipDirection = 0
        uiHandler.removeCallbacks(skipTickRunnable)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        showBackButton()
        when (event.keyCode) {
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                if (event.action == KeyEvent.ACTION_DOWN) { handleBack(); return true }
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (event.action == KeyEvent.ACTION_DOWN) { togglePlayPause(); return true }
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                return when (event.action) {
                    KeyEvent.ACTION_DOWN -> { startSkipRamp(-1); true }
                    KeyEvent.ACTION_UP   -> { stopSkipRamp();    true }
                    else -> super.dispatchKeyEvent(event)
                }
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                return when (event.action) {
                    KeyEvent.ACTION_DOWN -> { startSkipRamp(+1); true }
                    KeyEvent.ACTION_UP   -> { stopSkipRamp();    true }
                    else -> super.dispatchKeyEvent(event)
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun showBackButton() {
        uiHandler.removeCallbacks(hideBackRunnable)
        binding.btnPlayerBack.visibility = View.VISIBLE
        uiHandler.postDelayed(hideBackRunnable, 3000)
    }

    private fun handleBack() {
        when {
            customView != null -> {
                customViewCallback?.onCustomViewHidden()
                binding.fullscreenContainer.removeAllViews()
                binding.fullscreenContainer.visibility = View.GONE
                binding.playerWebView.visibility = View.VISIBLE
                customView = null; customViewCallback = null
            }
            binding.playerWebView.canGoBack() -> binding.playerWebView.goBack()
            else -> finish()
        }
    }

    private fun errorHtml(msg: String) = "<html><body style=\"background:#070D18;color:#fff;font-family:sans-serif;display:flex;flex-direction:column;align-items:center;justify-content:center;height:100vh;margin:0;text-align:center\"><div style=\"font-size:48px;margin-bottom:16px\">⚠️</div><h2 style=\"color:#4A9EFF;margin:0 0 12px\">Playback Error</h2><p style=\"color:#6688AA;max-width:400px\">$msg</p><button onclick=\"location.reload()\" style=\"margin-top:24px;padding:12px 32px;background:#1A6EFF;color:#fff;border:none;border-radius:8px;font-size:14px;cursor:pointer\">↺ Retry</button></body></html>"
}
package eu.kanade.tachiyomi.network

import android.content.Context
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import okhttp3.Cache
import okhttp3.CompressionInterceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.brotli.BrotliInterceptor
import okhttp3.zstd.Zstd
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

class NetworkHelper private constructor(context: Context) {
    private val appContext = context.applicationContext

    val cookieJar = AndroidCookieJar()

    /**
     * The shared client: one connection pool, dispatcher, cookie jar and HTTP cache for
     * the whole app. Code that needs other timeouts or headers derives its own client
     * from it with [OkHttpClient.newBuilder]; the copy keeps sharing the pool and cache.
     */
    val client: OkHttpClient

    /** Same as [client]; kept because manga extensions loaded into the app expect it. */
    val cloudflareClient: OkHttpClient

    /**
     * Client for video and audio: longer read timeout and HTTP/1.1 only, because some
     * stream servers answer range requests over HTTP/2 unreliably. It has no HTTP cache:
     * downloaded video is kept by the video cache instead.
     */
    val mediaClient: OkHttpClient

    /**
     * The media client with certificate checks turned off. It is used only for a stream
     * whose certificate the device rejects, and never for API requests, because those
     * carry the login token.
     */
    val trustAllClient: OkHttpClient

    /**
     * Client for image loading. Coil keeps its own disk cache, so responses are not
     * stored a second time in the HTTP cache.
     */
    val imageClient: OkHttpClient

    init {
        client = OkHttpClient.Builder()
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))
            .addInterceptor(CloudflareInterceptor(appContext, cookieJar, ::defaultUserAgentProvider))
            .addInterceptor { chain ->
                val request = chain.request()
                val host = request.url.host
                // Ensure Referer is always set for aniwave sites (required by their API)
                val newRequest = if (!request.headers.names().any { it.equals("Referer", ignoreCase = true) }
                    && (host.contains("animewave") || host.contains("aniwave"))) {
                    request.newBuilder()
                        .header("Referer", "https://$host/")
                        .build()
                } else {
                    request
                }
                chain.proceed(newRequest)
            }
            // Brotli and Zstd: servers that support them send clearly smaller pages and
            // JSON than with gzip alone. Responses are decompressed transparently.
            .addInterceptor(BrotliInterceptor)
            .addInterceptor(CompressionInterceptor(Zstd))
            .cookieJar(cookieJar)
            .cache(Cache(File(appContext.cacheDir, "http_cache"), 150L * 1024 * 1024))
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
        cloudflareClient = client

        mediaClient = client.newBuilder()
            .cache(null)
            .readTimeout(60, TimeUnit.SECONDS)
            .protocols(listOf(Protocol.HTTP_1_1))
            .build()

        imageClient = client.newBuilder()
            .cache(null)
            .build()

        // A trust manager that accepts every chain. It is installed in this one client
        // only; the app-wide defaults of HttpsURLConnection stay untouched, so every
        // other connection is still checked against the system's trusted certificates.
        val defaultTrustManager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers
            .filterIsInstance<X509TrustManager>()
            .first()
        val trustAllManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = defaultTrustManager.acceptedIssuers
        }
        val trustAllContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustAllManager), SecureRandom())
        }
        trustAllClient = mediaClient.newBuilder()
            .sslSocketFactory(trustAllContext.socketFactory, trustAllManager)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    fun defaultUserAgentProvider(): String {
        return "Mozilla/5.0 (Android 14; Mobile; rv:120.0) Gecko/120.0 Firefox/120.0"
    }

    /**
     * A builder for a client with its own timeouts or headers. The built client shares
     * the connection pool and the request threads with [client], so the app does not keep
     * a separate pool and a separate set of idle threads for every component.
     */
    fun newClientBuilder(): OkHttpClient.Builder = OkHttpClient.Builder()
        .connectionPool(client.connectionPool)
        .dispatcher(client.dispatcher)

    companion object {
        @Volatile
        private var instance: NetworkHelper? = null

        @Volatile
        private var appContext: Context? = null

        fun getInstance(context: Context): NetworkHelper {
            appContext = context.applicationContext
            return getInstance()
        }

        fun getInstance(): NetworkHelper {
            val ctx = appContext ?: throw IllegalStateException(
                "NetworkHelper not initialized; call getInstance(context) first",
            )
            return instance ?: synchronized(this) {
                instance ?: NetworkHelper(ctx).also { instance = it }
            }
        }
    }
}

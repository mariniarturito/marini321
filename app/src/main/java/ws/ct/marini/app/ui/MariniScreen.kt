package ws.ct.marini.app.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ws.ct.marini.app.R
import ws.ct.marini.app.webview.DownloadHelper
import ws.ct.marini.app.webview.MariniConfig
import ws.ct.marini.app.webview.MariniWebChromeClient
import ws.ct.marini.app.webview.MariniWebViewClient
import ws.ct.marini.app.webview.MariniWebViewFactory
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ConnectionError(
    val title: String,
    val detail: String
)

private data class PendingDownload(
    val url: String,
    val userAgent: String,
    val contentDisposition: String,
    val mimeType: String
)

@Composable
fun MariniScreen(
    savedState: Bundle?,
    onWebViewCreated: (WebView) -> Unit,
    onInitialStateRestored: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var isInitialLoading by remember { mutableStateOf(savedState == null) }
    var connectionError by remember { mutableStateOf<ConnectionError?>(null) }

    // Estados pendentes para callbacks que exigem permissão em tempo de execução
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }
    var pendingGeolocation by remember {
        mutableStateOf<Pair<String, GeolocationPermissions.Callback>?>(null)
    }
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }

    // 1. Seletor de arquivos e câmera para <input type="file">
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        val cameraUri = pendingCameraUri
        pendingFileCallback = null
        pendingCameraUri = null

        if (callback == null) return@rememberLauncherForActivityResult

        if (result.resultCode != Activity.RESULT_OK) {
            callback.onReceiveValue(null)
            return@rememberLauncherForActivityResult
        }

        val data = result.data
        val uris = mutableListOf<Uri>()

        val clipData = data?.clipData
        if (clipData != null && clipData.itemCount > 0) {
            for (i in 0 until clipData.itemCount) {
                clipData.getItemAt(i).uri?.let(uris::add)
            }
        } else if (data?.data != null) {
            uris.add(data.data!!)
        } else if (cameraUri != null) {
            uris.add(cameraUri)
        }

        callback.onReceiveValue(if (uris.isNotEmpty()) uris.toTypedArray() else null)
    }

    // 2. Permissões de câmera e microfone (WebRTC / getUserMedia)
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val request = pendingPermissionRequest
        pendingPermissionRequest = null
        if (request == null) return@rememberLauncherForActivityResult

        val grantedResources = mutableListOf<String>()
        for (resource in request.resources) {
            when (resource) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                    if (results[Manifest.permission.CAMERA] == true ||
                        context.hasPermission(Manifest.permission.CAMERA)
                    ) {
                        grantedResources.add(resource)
                    }
                }
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                    if (results[Manifest.permission.RECORD_AUDIO] == true ||
                        context.hasPermission(Manifest.permission.RECORD_AUDIO)
                    ) {
                        grantedResources.add(resource)
                    }
                }
            }
        }

        if (grantedResources.isNotEmpty()) {
            request.grant(grantedResources.toTypedArray())
        } else {
            request.deny()
        }
    }

    // 3. Permissão de geolocalização
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val entry = pendingGeolocation
        pendingGeolocation = null
        if (entry == null) return@rememberLauncherForActivityResult

        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
            context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)

        entry.second.invoke(entry.first, granted, false)
    }

    // 4. Permissão de armazenamento legado (Android <= 9) para downloads
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val dl = pendingDownload
        pendingDownload = null
        if (granted && dl != null) {
            DownloadHelper.enqueue(
                context = context,
                url = dl.url,
                userAgent = dl.userAgent,
                contentDisposition = dl.contentDisposition,
                mimeType = dl.mimeType
            )
        }
    }

    // 5. Permissão opcional de notificação no Android 13+ para mostrar progresso do download
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val dl = pendingDownload
        pendingDownload = null
        if (dl != null) {
            DownloadHelper.enqueue(
                context = context,
                url = dl.url,
                userAgent = dl.userAgent,
                contentDisposition = dl.contentDisposition,
                mimeType = dl.mimeType
            )
        }
    }

    // Função auxiliar para disparar seletor de arquivos com opção de câmera
    fun launchFileChooser(
        params: WebChromeClient.FileChooserParams?,
        callback: ValueCallback<Array<Uri>>
    ) {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = callback

        val acceptTypes = params?.acceptTypes
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val allowsMultiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val wantsCamera = acceptTypes.isEmpty() || acceptTypes.any {
            it.startsWith("image/", ignoreCase = true) || it == "*/*"
        }

        val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (acceptTypes.size == 1) acceptTypes.first() else "*/*"
            if (acceptTypes.size > 1) {
                putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes.toTypedArray())
            }
            if (allowsMultiple) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
        }

        val extraIntents = mutableListOf<Intent>()
        if (wantsCamera && context.hasPermission(Manifest.permission.CAMERA)) {
            createCameraCaptureIntent(context)?.let { (intent, uri) ->
                pendingCameraUri = uri
                extraIntents.add(intent)
            }
        }

        val chooserIntent = Intent(Intent.ACTION_CHOOSER).apply {
            putExtra(Intent.EXTRA_INTENT, contentIntent)
            if (extraIntents.isNotEmpty()) {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents.toTypedArray())
            }
        }

        try {
            fileChooserLauncher.launch(chooserIntent)
        } catch (_: Exception) {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            pendingCameraUri = null
        }
    }

    // Gerencia ciclo de vida da WebView corretamente
    DisposableEffect(lifecycleOwner, webView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webView?.onResume()
                Lifecycle.Event.ON_PAUSE -> {
                    CookieManager.getInstance().flush()
                    webView?.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            CookieManager.getInstance().flush()
            webView?.apply {
                stopLoading()
                destroy()
            }
            webView = null
        }
    }

    // Botão / gesto Voltar do Android navega pelo histórico da WebView
    BackHandler(enabled = canGoBack) {
        val view = webView
        if (view != null && view.canGoBack()) {
            view.goBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MariniWebViewFactory.create(
                    context = ctx,
                    webViewClient = MariniWebViewClient(
                        context = ctx,
                        onPageFinished = { view ->
                            isInitialLoading = false
                            canGoBack = view.canGoBack()
                            CookieManager.getInstance().flush()
                        },
                        onHistoryUpdated = { hasBack ->
                            canGoBack = hasBack
                        },
                        onMainFrameError = { title, detail ->
                            isInitialLoading = false
                            connectionError = ConnectionError(title, detail)
                        },
                        onClearError = {
                            connectionError = null
                        }
                    ),
                    webChromeClient = MariniWebChromeClient(
                        onShowFileChooser = { _, filePathCallback, fileChooserParams ->
                            launchFileChooser(fileChooserParams, filePathCallback)
                            true
                        },
                        onPermissionRequest = { request ->
                            val originUri = request.origin
                            val isTrusted = originUri.scheme.equals("https", ignoreCase = true) &&
                                MariniConfig.isAllowedHost(originUri.host)

                            if (!isTrusted) {
                                request.deny()
                                return@MariniWebChromeClient
                            }

                            val neededPermissions = mutableListOf<String>()
                            val alreadyGranted = mutableListOf<String>()

                            for (resource in request.resources) {
                                when (resource) {
                                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                                        if (context.hasPermission(Manifest.permission.CAMERA)) {
                                            alreadyGranted.add(resource)
                                        } else {
                                            neededPermissions.add(Manifest.permission.CAMERA)
                                        }
                                    }
                                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                                        if (context.hasPermission(Manifest.permission.RECORD_AUDIO)) {
                                            alreadyGranted.add(resource)
                                        } else {
                                            neededPermissions.add(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                }
                            }

                            if (neededPermissions.isNotEmpty()) {
                                pendingPermissionRequest = request
                                mediaPermissionLauncher.launch(neededPermissions.toTypedArray())
                            } else if (alreadyGranted.isNotEmpty()) {
                                request.grant(alreadyGranted.toTypedArray())
                            } else {
                                request.deny()
                            }
                        },
                        onGeolocationRequest = { origin, callback ->
                            val originUri = Uri.parse(origin)
                            val isTrusted = originUri.scheme.equals("https", ignoreCase = true) &&
                                MariniConfig.isAllowedHost(originUri.host)

                            if (!isTrusted) {
                                callback.invoke(origin, false, false)
                                return@MariniWebChromeClient
                            }

                            val hasLocation =
                                context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
                                    context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)

                            if (hasLocation) {
                                callback.invoke(origin, true, false)
                            } else {
                                pendingGeolocation = origin to callback
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        },
                        onPageProgressChanged = { view, progress ->
                            if (progress >= 90 && isInitialLoading && connectionError == null) {
                                isInitialLoading = false
                            }
                            canGoBack = view?.canGoBack() ?: false
                        }
                    ),
                    onDownloadRequested = { url, userAgent, contentDisposition, mimeType ->
                        when {
                            url.startsWith("blob:", ignoreCase = true) -> {
                                webView?.let { activeView ->
                                    DownloadHelper.downloadBlob(
                                        webView = activeView,
                                        blobUrl = url,
                                        mimeType = mimeType
                                    )
                                }
                            }
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                                !context.hasPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) -> {
                                pendingDownload = PendingDownload(url, userAgent, contentDisposition, mimeType)
                                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            }
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS) -> {
                                pendingDownload = PendingDownload(url, userAgent, contentDisposition, mimeType)
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            else -> {
                                DownloadHelper.enqueue(
                                    context = context,
                                    url = url,
                                    userAgent = userAgent,
                                    contentDisposition = contentDisposition,
                                    mimeType = mimeType
                                )
                            }
                        }
                    }
                ).also { created ->
                    webView = created
                    onWebViewCreated(created)
                    if (savedState != null) {
                        created.restoreState(savedState)
                        onInitialStateRestored()
                    } else {
                        created.loadUrl(MariniConfig.SITE_URL)
                    }
                }
            }
        )

        // Tela simples de carregamento enquanto o site abre pela primeira vez
        AnimatedVisibility(
            visible = isInitialLoading && connectionError == null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }

        // Tela simples de erro de conexão com opção de tentar novamente
        val error = connectionError
        AnimatedVisibility(
            visible = error != null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150))
        ) {
            if (error != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_connection_off),
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground)
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = error.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = error.detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(28.dp))
                        Button(
                            onClick = {
                                connectionError = null
                                isInitialLoading = true
                                val currentView = webView
                                val currentUrl = currentView?.url
                                if (currentView == null) return@Button
                                if (currentUrl.isNullOrBlank() || currentUrl == "about:blank") {
                                    currentView.loadUrl(MariniConfig.SITE_URL)
                                } else {
                                    currentView.reload()
                                }
                            }
                        ) {
                            Text(text = stringResource(R.string.retry))
                        }
                    }
                }
            }
        }
    }
}

private fun android.content.Context.hasPermission(permission: String): Boolean {
    return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}

private fun createCameraCaptureIntent(context: android.content.Context): Pair<Intent, Uri>? {
    return try {
        val capturesDir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val imageFile = File(capturesDir, "MARINI_${timeStamp}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            imageFile
        )
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        intent to uri
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

package com.phoneuse.auth

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.phoneuse.app.AppGraph
import com.phoneuse.i18n.tr
import com.phoneuse.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit

/** Only presentation state survives a screen change. OAuth values stay inside PlanLogin. */
internal sealed interface SignInState {
    data object Idle : SignInState
    data object Waiting : SignInState
    data object Verifying : SignInState
    data class Failed(val message: String) : SignInState
    data class Done(val planEnabled: Boolean) : SignInState
}

/** One request per process, confined to Main. The browser is a child of the launching activity. */
internal object PlanSignIn {
    private const val REQUEST = 0x5011
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val status = MutableStateFlow<SignInState>(SignInState.Idle)
    val state = status.asStateFlow()
    private val manualCallback = MutableStateFlow<PlanManualCallbackSubmitter?>(null)
    val manualCallbackSubmitter = manualCallback.asStateFlow()
    private var job: Job? = null
    private var host = WeakReference<Activity>(null)
    private var browserOpen = false

    fun attach(activity: Activity) {
        host = WeakReference(activity)
        if (browserOpen && status.value != SignInState.Waiting) closeBrowser()
    }

    fun detach(activity: Activity) {
        if (host.get() === activity) host.clear()
    }

    fun consume(result: SignInState) {
        if (result is SignInState.Done || result is SignInState.Failed) status.compareAndSet(result, SignInState.Idle)
    }

    fun cancel() {
        if (status.value == SignInState.Waiting) job?.cancel()
    }

    suspend fun cancelAndWait() {
        job?.cancelAndJoin()
        status.value = SignInState.Idle
    }

    fun start(chosen: PlanRegistration?, consent: Boolean) {
        if (job != null) return
        val app = host.get()?.applicationContext ?: return
        manualCallback.value = null
        status.value = SignInState.Waiting
        val next = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val store = SettingsPlanStore(AppGraph.settings)
                val previous = store.load()
                val current = previous.takeIf { consent }
                val selected = current?.let { PlanRegistration(it.clientId, it.subject, it.email) } ?: chosen
                // Interactive sign-in must not inherit the long timeout used by streaming model calls.
                val http = AppGraph.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()
                val client = PlanTokenClient(http, exchangeRetryMs = listOf(1_000, 2_000))
                val login = PlanLogin(http, store, client, onCallback = {
                    status.value = SignInState.Verifying
                    closeBrowser()
                })
                val signed = login.login(
                    selected,
                    consent,
                    current?.idToken,
                    onManualCallbackReady = { manualCallback.value = it },
                ) { url ->
                    status.value = SignInState.Waiting
                    openBrowser(url)
                }
                if (previous != null) AppGraph.runner.stop()
                status.value = SignInState.Done(signed.canUsePlan)
            } catch (e: CancellationException) {
                status.value = SignInState.Idle
                throw e
            } catch (e: AuthException) {
                status.value = SignInState.Failed(e.message ?: failure())
            } catch (_: Exception) {
                status.value = SignInState.Failed(failure())
            } finally {
                manualCallback.value = null
                closeBrowser()
                job = null
                try {
                    app.stopService(Intent(app, SignInService::class.java))
                } catch (_: SecurityException) {
                    // The short service also stops itself.
                }
            }
        }
        job = next
        next.start()
    }

    private fun failure() = if (status.value == SignInState.Verifying) {
        tr("Approval received, but the session could not be saved. Try again.", "승인 응답을 받았지만 로그인을 완료하지 못했어요. 다시 시도해 주세요.")
    } else tr("Couldn't start sign-in. Try again.", "로그인을 시작하지 못했어요. 다시 시도해 주세요.")

    @Suppress("DEPRECATION") // finishActivity needs the same explicit request code to dismiss just this tab.
    private fun openBrowser(url: String) {
        val activity = host.get() ?: throw AuthException(failure())
        val tab = CustomTabsIntent.Builder().setShowTitle(true).build().intent.setData(Uri.parse(url))
        try {
            // Start while the app is visible. A restricted service must not prevent browser sign-in.
            try {
                activity.startService(Intent(activity, SignInService::class.java))
            } catch (_: IllegalStateException) {
                // The activity moved to the background.
            } catch (_: SecurityException) {
                // A managed device may restrict services.
            }
            activity.startActivityForResult(tab, REQUEST)
            browserOpen = true
        } catch (_: ActivityNotFoundException) {
            throw AuthException(tr("Couldn't open the browser", "브라우저를 열 수 없어요"))
        }
    }

    private fun closeBrowser() {
        if (!browserOpen) return
        val activity = host.get() ?: return
        browserOpen = false
        try {
            activity.finishActivity(REQUEST)
            // Chrome can replace its launch activity, losing the for-result association. Reuse our task.
            if (status.value == SignInState.Verifying && !activity.hasWindowFocus()) {
                activity.startActivity(
                    Intent(activity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            }
        } catch (_: RuntimeException) {
            // Task restoration is best-effort. Never discard a good callback if Android denies the return.
        }
    }
}

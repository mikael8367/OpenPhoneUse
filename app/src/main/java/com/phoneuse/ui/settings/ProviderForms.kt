package com.phoneuse.ui.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.app.AppGraph
import com.phoneuse.app.AuthMode
import com.phoneuse.app.CompatibleEndpoints
import com.phoneuse.app.ModelProviders
import com.phoneuse.app.SettingsStore
import com.phoneuse.auth.PlanAuth
import com.phoneuse.auth.PlanConfig
import com.phoneuse.auth.PlanRegistration
import com.phoneuse.auth.PlanSignIn
import com.phoneuse.auth.PlanTokenClient
import com.phoneuse.auth.SettingsPlanStore
import com.phoneuse.auth.SignInState
import com.phoneuse.i18n.tr
import com.phoneuse.ui.theme.BodyText
import com.phoneuse.ui.theme.LinkText
import com.phoneuse.ui.theme.PuDialog
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * The ChatGPT plan sign-in: the browser approval, the account in use with sign-out and "another account", the
 * plan permission when it was not granted, and saved accounts to continue with. [onSignedIn] runs once a sign-in
 * with plan use lands.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatGptSignInSection(settings: SettingsStore, http: OkHttpClient, account: AccountInfo, onChanged: () -> Unit, onSignedIn: () -> Unit) {
    val c = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val login by PlanSignIn.state.collectAsState()
    val manualCallbackSubmitter by PlanSignIn.manualCallbackSubmitter.collectAsState()
    val busy = login == SignInState.Waiting || login == SignInState.Verifying
    var error by remember { mutableStateOf<String?>(null) }
    var manualCallbackAvailable by remember { mutableStateOf(false) }
    var manualCallbackText by remember { mutableStateOf("") }
    var manualCallbackSending by remember { mutableStateOf(false) }
    var manualCallbackError by remember { mutableStateOf<String?>(null) }
    var signingOut by remember { mutableStateOf(false) }
    var planWelcome by rememberSaveable { mutableStateOf(false) }
    val planStore = remember(settings) { SettingsPlanStore(settings) }
    val savedAccounts by produceState(emptyList<PlanRegistration>(), account, login) {
        // Off the main thread: reading them decrypts with the Keystore.
        value = runCatching { withContext(Dispatchers.Default) { planStore.registrations() } }.getOrDefault(value)
    }
    val openUsage = {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PlanConfig.MANAGE_USAGE_URL))) }
        Unit
    }
    // [chosen] null registers a new account; [consent] asks the signed-in account for the plan permission again.
    val startSignIn: (PlanRegistration?, Boolean) -> Unit = { chosen, consent ->
        error = null
        PlanSignIn.start(chosen, consent)
    }
    LaunchedEffect(login) {
        if (login == SignInState.Waiting) {
            delay(10_000)
            if (PlanSignIn.state.value == SignInState.Waiting) manualCallbackAvailable = true
        } else {
            manualCallbackAvailable = false
            manualCallbackText = ""
            manualCallbackSending = false
            manualCallbackError = null
        }
    }
    var wasSignedIn by remember { mutableStateOf(account.chatGptSignedIn && account.planEnabled) }
    LaunchedEffect(account.chatGptSignedIn, account.planEnabled) {
        val now = account.chatGptSignedIn && account.planEnabled
        if (now && !wasSignedIn) onSignedIn()
        wasSignedIn = now
    }
    LaunchedEffect(account.chatGptSignedIn, account.planEnabled, account.mode) {
        if (account.mode == AuthMode.CHATGPT && account.chatGptSignedIn && account.planEnabled && settings.claimPlanWelcome()) planWelcome = true
    }
    if (planWelcome) {
        PuDialog(tr("You're using your ChatGPT plan", "ChatGPT 요금제를 사용하고 있어요"), { planWelcome = false }, tr("Got it", "확인"), { planWelcome = false }, dismiss = null) {
            BodyText(tr("Eligible AI requests in this app use your ChatGPT plan. Its 5-hour and weekly usage shows in the model menu and in Settings › AI models. ", "이 앱의 AI 요청은 ChatGPT 요금제를 사용해요. 5시간·주간 사용량은 모델 메뉴와 설정 › AI 모델에서 볼 수 있어요. ") + backgroundUseNote())
            LinkText(tr("View on the web", "웹에서 보기"), onClick = openUsage)
        }
    }

    when {
        busy -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val waiting = login == SignInState.Waiting
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spinner()
                Spacer(Modifier.width(10.dp))
                Text(
                    if (waiting) tr("Waiting for browser approval. Use the same phone profile for both apps.", "브라우저 승인을 기다리고 있어요. 앱과 브라우저를 같은 프로필에서 열어 주세요.")
                    else tr("Verifying your sign-in…", "로그인을 확인하고 있어요…"),
                    Modifier.weight(1f), fontSize = 13.sp, lineHeight = 18.sp, color = c.text2,
                )
                if (waiting) ChipButton(tr("Cancel", "취소"), PlanSignIn::cancel)
            }
            if (waiting && manualCallbackAvailable) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallBody(tr(
                        "If the browser shows an error at 127.0.0.1, a VPN or proxy may be blocking the callback. Copy the full browser address and paste it here.",
                        "브라우저에서 127.0.0.1 오류가 보이면 VPN이나 프록시가 로그인을 막고 있을 수 있어요. 브라우저 주소 전체를 복사해 여기에 붙여 넣으세요.",
                    ))
                    FieldBox(
                        manualCallbackText,
                        { manualCallbackText = it.take(4_096); manualCallbackError = null },
                        tr("Paste the callback URL", "로그인 반환 주소 붙여 넣기"),
                        tr("Paste the callback URL", "로그인 반환 주소 붙여 넣기"),
                        keyboard = KeyboardType.Uri,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChipButton(
                            if (manualCallbackSending) tr("Continuing…", "계속 중…") else tr("Continue", "계속"),
                            {
                                val pasted = manualCallbackText.trim()
                                manualCallbackText = ""
                                manualCallbackError = null
                                manualCallbackSending = true
                                scope.launch {
                                    val accepted = runCatching { manualCallbackSubmitter?.invoke(pasted) == true }.getOrDefault(false)
                                    manualCallbackSending = false
                                    if (!accepted && PlanSignIn.state.value == SignInState.Waiting) {
                                        manualCallbackError = tr(
                                            "That address was not accepted. Paste the full callback address from the browser and try again.",
                                            "주소를 확인하지 못했어요. 브라우저의 로그인 반환 주소 전체를 붙여 넣고 다시 시도해 주세요.",
                                        )
                                    }
                                }
                            },
                            kind = ChipKind.PRIMARY,
                            enabled = manualCallbackText.isNotBlank() && manualCallbackSubmitter != null && !manualCallbackSending,
                        )
                        manualCallbackError?.let { SmallBody(it, c.danger) }
                    }
                }
            }
        }
        account.chatGptSignedIn -> {
            CardTitle(account.email ?: tr("ChatGPT account", "ChatGPT 계정"))
            if (account.planEnabled) SmallBody(tr("Using your ChatGPT plan", "ChatGPT 요금제 사용 중"))
            else SmallBody(tr("ChatGPT plan use isn't allowed for this sign-in. Allow it to use this account for tasks.", "이 로그인은 ChatGPT 요금제 사용이 허용되지 않았어요. 작업에 쓰려면 허용해 주세요."))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!account.planEnabled) ChipButton(tr("Allow plan use", "요금제 사용 허용"), { startSignIn(null, true) }, kind = ChipKind.PRIMARY, enabled = !signingOut)
                ChipButton(tr("Use another account", "다른 계정 사용"), {
                    // Like Sign out, a run holding this sign-in stops. The sign-in itself stays
                    // until the new one is done, and if that fails or is cancelled (PlanLogin).
                    AppGraph.runner.stop()
                    // Another account has its own limits; the last ones shown were this one's.
                    scope.launch { runCatching { AppGraph.usage.clearPlanLimits() } }
                    startSignIn(null, false)
                }, enabled = !signingOut)
                ChipButton(if (signingOut) tr("Signing out…", "로그아웃 중…") else tr("Sign out", "로그아웃"), {
                    signingOut = true
                    // Not tied to this screen: the revocation ends in bounded time and its outcome must reach the user.
                    scope.launch(NonCancellable) {
                        AppGraph.runner.stop()
                        // The account's registration stays, so signing in again does not register it again.
                        runCatching { AppGraph.usage.clearPlanLimits() }
                        val confirmed = PlanAuth(planStore, PlanTokenClient(http)).signOut()
                        ModelCatalogs.forget(AuthMode.CHATGPT)
                        // Like every removal: if ChatGPT was the default, another connected AI takes over.
                        moveDefaultOff(settings, AuthMode.CHATGPT)
                        signingOut = false
                        onChanged()
                        if (!confirmed) {
                            val notice = tr(
                                "Signed out on this phone, but OpenAI didn't confirm it ended the session. You can disconnect the app in ChatGPT Settings.",
                                "이 폰에서는 로그아웃했지만 OpenAI에서 세션 종료를 확인하지 못했어요. ChatGPT 설정에서 앱 연결을 해제할 수 있어요.",
                            )
                            error = notice
                            Toast.makeText(context, notice, Toast.LENGTH_LONG).show()
                        }
                    }
                }, kind = ChipKind.DANGER, enabled = !signingOut)
            }
        }
        else -> {
            CardTitle(tr("Sign in with ChatGPT", "ChatGPT로 로그인"))
            SmallBody(tr("Requests use the usage included in your ChatGPT plan. After approving in the browser, the app reopens to verify. ", "요청은 ChatGPT 요금제에 포함된 사용량을 써요. 브라우저에서 승인하면 앱으로 돌아와 확인해요. ") + backgroundUseNote())
            val secondaryProfile = remember(context) {
                android.os.Build.VERSION.SDK_INT >= 33 && context.getSystemService(android.os.UserManager::class.java).isProfile
            }
            if (secondaryProfile) SmallBody(tr("This app is in a separate phone profile. If approval times out, open the app and browser in the same profile.", "별도 프로필에서 실행 중이에요. 승인 후 시간이 초과되면 앱과 브라우저를 같은 프로필에서 열어 주세요."), c.text2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // A saved account signs in under its own registration; any other account registers its own.
                for (saved in savedAccounts) {
                    ChipButton(tr("Continue as ", "계속하기 · ") + saved.label(savedAccounts), { startSignIn(saved, false) }, kind = ChipKind.PRIMARY)
                }
                ChipButton(
                    if (savedAccounts.isEmpty()) tr("Continue with ChatGPT", "ChatGPT로 계속하기") else tr("Use a different ChatGPT account", "다른 ChatGPT 계정 사용"),
                    { startSignIn(null, false) }, kind = if (savedAccounts.isEmpty()) ChipKind.PRIMARY else ChipKind.QUIET,
                )
            }
            // The consent page says this for every app registered through the open-source flow.
            SmallBody(tr("This app registers itself with OpenAI the first time you sign in, so OpenAI's consent page may say it hasn't verified this app. Continue only if you trust it.", "이 앱은 처음 로그인할 때 OpenAI에 직접 등록해서, OpenAI 동의 화면에 이 앱이 검증되지 않았다고 나올 수 있어요. 믿을 수 있는 경우에만 계속해 주세요."))
        }
    }
    ((login as? SignInState.Failed)?.message ?: error)?.let { SmallBody(it, c.danger) }
}

/**
 * [AuthMode.COMPATIBLE]: a known server or any address, and its key (none for a local server). Saving checks that
 * the server answers with a model list, and offers to save anyway when it could not be reached.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CompatibleServerFields(settings: SettingsStore, http: OkHttpClient, account: AccountInfo, onSaved: () -> Unit) {
    val c = pu
    val scope = rememberCoroutineScope()
    var urlText by remember { mutableStateOf(account.compatibleBaseUrl) }
    var keyText by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf<String?>(null) }
    var offerAnyway by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val (url, key) = settings.compatibleCredentials()
        if (urlText == account.compatibleBaseUrl && keyText.isEmpty()) {
            urlText = url
            keyText = key
        }
    }
    val preset = CompatibleEndpoints.PRESETS.firstOrNull { it.baseUrl == urlText.trim() }
    SmallBody(tr("Any server with an OpenAI-style API. The model must support tool calling and read images: the model always gets screenshots.", "OpenAI 방식 API를 쓰는 서버면 연결할 수 있어요. 모델이 도구 호출과 이미지 읽기를 지원해야 해요(화면 캡처를 항상 보내요)."))
    val (hosted, onPhone) = CompatibleEndpoints.PRESETS.partition { it.needsKey }
    for ((title, group) in listOf(tr("Online services", "온라인 서비스") to hosted, tr("On this phone", "이 폰에서 실행") to onPhone)) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.textSub)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (p in group) {
                ChipButton(p.name, {
                    if (urlText != p.baseUrl) keyText = ""
                    urlText = p.baseUrl
                    saved = false
                    urlError = null
                }, kind = if (p == preset) ChipKind.PRIMARY else ChipKind.QUIET)
            }
        }
    }
    FieldBox(urlText, { if (urlText != it) keyText = ""; urlText = it; saved = false; urlError = null; offerAnyway = false }, "https://…/v1", tr("Server address", "서버 주소"), keyboard = KeyboardType.Uri)
    FieldBox(
        keyText, { keyText = it; saved = false; offerAnyway = false },
        if (preset?.needsKey == false) tr("API key (leave empty for a local server)", "API 키 (로컬 서버는 비워 두세요)") else tr("API key", "API 키"),
        tr("API key", "API 키"), secret = true,
    )
    urlError?.let { SmallBody(it, c.danger) }
    val save: (Boolean) -> Unit = save@{ check ->
        when (val parsed = CompatibleEndpoints.parse(urlText)) {
            is CompatibleEndpoints.Parsed.Ok -> scope.launch {
                checking = true
                urlError = null
                offerAnyway = false
                try {
                    val entered = keyText.trim()
                    val listed = if (check) {
                        try {
                            ModelProviders.listModels(AuthMode.COMPATIBLE, entered, http, parsed.baseUrl)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            urlError = tr("The server didn't answer with a model list: ", "서버가 모델 목록을 주지 않았어요: ") + (e.message ?: e.javaClass.simpleName).take(120)
                            offerAnyway = true
                            return@launch
                        }
                    } else emptyList()
                    settings.saveCompatibleServer(parsed.baseUrl, entered)
                    if (settings.compatibleCredentials() != (parsed.baseUrl to entered)) {
                        urlError = tr("Could not read back the saved server and key. Save again.", "저장한 서버와 키를 다시 읽지 못했어요. 다시 저장해 주세요.")
                        return@launch
                    }
                    if (listed.isNotEmpty()) settings.rememberListedModels(AuthMode.COMPATIBLE, listed, parsed.baseUrl)
                    if (check) ModelCatalogs.put(AuthMode.COMPATIBLE, listed, parsed.baseUrl) else ModelCatalogs.forget(AuthMode.COMPATIBLE)
                    urlText = parsed.baseUrl
                    saved = true
                    onSaved()
                } finally {
                    checking = false
                }
            }
            CompatibleEndpoints.Parsed.NeedsHttps -> urlError = tr(
                "Plain http works only for a server on this phone (localhost). Use https for other servers.",
                "http 주소는 이 폰 안의 서버(localhost)만 쓸 수 있어요. 다른 서버는 https 주소를 넣어 주세요.",
            )
            CompatibleEndpoints.Parsed.Invalid -> urlError =
                tr("Enter the server address, e.g. https://openrouter.ai/api/v1", "서버 주소를 넣어 주세요. 예: https://openrouter.ai/api/v1")
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        if (offerAnyway) ChipButton(tr("Save anyway", "그래도 저장"), { save(false) }, enabled = !checking)
        ChipButton(
            when {
                checking -> tr("Checking…", "확인 중…")
                saved -> tr("Saved", "저장됨")
                else -> tr("Connect", "연결하기")
            },
            { save(true) }, kind = ChipKind.PRIMARY, enabled = !checking && urlText.isNotBlank(),
        )
    }
}

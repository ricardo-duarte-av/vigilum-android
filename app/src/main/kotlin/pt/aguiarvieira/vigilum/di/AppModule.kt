package pt.aguiarvieira.vigilum.di

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import coil3.ImageLoader
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import pt.aguiarvieira.vigilum.BuildConfig
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.account.AccountRepository
import pt.aguiarvieira.vigilum.account.EncryptedTokenStore
import pt.aguiarvieira.vigilum.account.KeystoreSecretBox
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.account.SessionState
import pt.aguiarvieira.vigilum.account.TokenStore
import pt.aguiarvieira.vigilum.auth.SignInManager
import pt.aguiarvieira.vigilum.data.ReaderRepository
import pt.aguiarvieira.vigilum.data.SettingsRepository
import pt.aguiarvieira.vigilum.data.db.DatabaseProvider
import pt.aguiarvieira.vigilum.data.sync.SyncCoordinator
import pt.aguiarvieira.vigilum.data.sync.LiveUpdates
import pt.aguiarvieira.vigilum.media.AudioPlayer
import pt.aguiarvieira.vigilum.data.sync.SyncEngine
import pt.aguiarvieira.vigilum.data.FeedsRepository
import pt.aguiarvieira.vigilum.data.sync.SyncScheduler
import pt.aguiarvieira.vigilum.data.sync.WorkManagerSyncScheduler
import pt.aguiarvieira.vigilum.push.ArticleNotifications
import pt.aguiarvieira.vigilum.push.FcmBridge
import pt.aguiarvieira.vigilum.push.PushKeys
import pt.aguiarvieira.vigilum.push.PushManager
import pt.aguiarvieira.vigilum.ui.images.CoilImagePrefetcher
import pt.aguiarvieira.vigilum.ui.images.buildImageLoader
import pt.aguiarvieira.vigilum.net.AuthInterceptor
import pt.aguiarvieira.vigilum.net.Discovery
import pt.aguiarvieira.vigilum.net.OAuthClient
import pt.aguiarvieira.vigilum.net.ServerGuard
import pt.aguiarvieira.vigilum.net.TokenAuthenticator
import pt.aguiarvieira.vigilum.net.VigilumApi
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ApplicationScope
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class BaseClient
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class AccountsStore
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class TokensStore
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class SignInStore
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class SettingsStore

/** The signed-in account, or null (a class, so Dagger needs no generic binding). */
class CurrentAccount(val flow: StateFlow<Account?>)

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    @Provides @Singleton @AccountsStore
    fun accountsStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("accounts") }

    @Provides @Singleton @TokensStore
    fun tokensStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("tokens") }

    @Provides @Singleton @SignInStore
    fun signInStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("signin") }

    @Provides @Singleton
    fun serverGuard(): ServerGuard = ServerGuard()

    /** Guarded client without credentials: discovery and the token endpoint. */
    @Provides @Singleton @BaseClient
    fun baseClient(guard: ServerGuard): OkHttpClient = OkHttpClient.Builder()
        .addNetworkInterceptor(guard)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** The app's client for everything else: adds and refreshes the access token. */
    @Provides @Singleton
    fun apiClient(@BaseClient base: OkHttpClient, session: Session): OkHttpClient = base.newBuilder()
        .addInterceptor(AuthInterceptor(session))
        .authenticator(TokenAuthenticator(session))
        .build()

    @Provides @Singleton
    fun oauthClient(@BaseClient client: OkHttpClient, json: Json) = OAuthClient(client, json)

    @Provides @Singleton
    fun discovery(@BaseClient client: OkHttpClient, guard: ServerGuard, json: Json) = Discovery(client, guard, json)

    @Provides @Singleton
    fun api(client: OkHttpClient, json: Json) = VigilumApi(client, json)

    @Provides @Singleton
    fun accountRepository(@AccountsStore store: DataStore<Preferences>, json: Json) = AccountRepository(store, json)

    @Provides @Singleton
    fun tokenStore(@TokensStore store: DataStore<Preferences>, json: Json): TokenStore =
        EncryptedTokenStore(store, KeystoreSecretBox(), json)

    @Provides @Singleton
    fun session(
        accounts: AccountRepository,
        tokens: TokenStore,
        oauth: OAuthClient,
        guard: ServerGuard,
        @ApplicationScope scope: CoroutineScope,
    ) = Session(accounts, tokens, oauth, guard, scope)

    @Provides @Singleton
    fun signInManager(
        @ApplicationContext context: Context,
        discovery: Discovery,
        oauth: OAuthClient,
        api: VigilumApi,
        session: Session,
        accounts: AccountRepository,
        guard: ServerGuard,
        @SignInStore store: DataStore<Preferences>,
        json: Json,
        @ApplicationScope scope: CoroutineScope,
    ) = SignInManager(
        discovery, oauth, api, session, accounts, guard, store, json, scope,
        redirectUri = "${BuildConfig.APPLICATION_ID}:/oauth/callback",
        deviceName = {
            Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
                ?: Build.MODEL
        },
    )

    @Provides @Singleton @SettingsStore
    fun settingsStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }

    @Provides @Singleton
    fun settings(@SettingsStore store: DataStore<Preferences>) = SettingsRepository(store)

    @Provides @Singleton
    fun databases(@ApplicationContext context: Context) = DatabaseProvider(context)

    @Provides @Singleton
    fun syncEngine(api: VigilumApi) = SyncEngine(api)

    @Provides @Singleton
    fun audioPlayer(@ApplicationContext context: Context) = AudioPlayer(context)

    /** Images go through the same guarded client: only the account's server. */
    @Provides @Singleton
    fun imageLoader(@ApplicationContext context: Context, client: OkHttpClient): ImageLoader = buildImageLoader(context, client)

    @Provides @Singleton
    fun syncScheduler(@ApplicationContext context: Context): SyncScheduler = WorkManagerSyncScheduler(context)

    @Provides @Singleton
    fun syncCoordinator(
        @ApplicationContext context: Context,
        session: Session,
        databases: DatabaseProvider,
        engine: SyncEngine,
        scheduler: SyncScheduler,
        settings: SettingsRepository,
        loader: ImageLoader,
        @ApplicationScope scope: CoroutineScope,
    ) = SyncCoordinator(
        session, databases, engine, scheduler, settings, CoilImagePrefetcher(context, loader), scope,
        unmetered = {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            !cm.isActiveNetworkMetered
        },
    )

    @Provides @Singleton
    fun pushKeys(@ApplicationContext context: Context) = PushKeys(context)

    @Provides @Singleton
    fun articleNotifications(@ApplicationContext context: Context, loader: ImageLoader) = ArticleNotifications(context, loader)

    @Provides @Singleton
    fun pushManager(
        @ApplicationContext context: Context,
        session: Session,
        discovery: Discovery,
        api: VigilumApi,
        keys: PushKeys,
        fcm: FcmBridge,
        notifications: ArticleNotifications,
        scheduler: SyncScheduler,
        json: Json,
        settings: SettingsRepository,
        @ApplicationScope scope: CoroutineScope,
    ) = PushManager(context, session, discovery, api, keys, fcm, notifications, scheduler, json, settings, scope)

    @Provides @Singleton
    fun feedsRepository(session: Session, api: VigilumApi, coordinator: SyncCoordinator) = FeedsRepository(session, api, coordinator)

    @Provides @Singleton
    fun currentAccount(session: Session, @ApplicationScope scope: CoroutineScope) = CurrentAccount(
        session.state.map { (it as? SessionState.SignedIn)?.account }
            .stateIn(scope, SharingStarted.Eagerly, session.currentAccount),
    )

    @Provides @Singleton
    fun readerRepository(account: CurrentAccount, databases: DatabaseProvider, coordinator: SyncCoordinator) =
        ReaderRepository(account = account.flow, databases = databases, onLocalChange = coordinator::requestFlush)

    /** The server's event stream while the app is visible. */
    @Provides @Singleton
    fun liveUpdates(
        client: OkHttpClient,
        account: CurrentAccount,
        coordinator: SyncCoordinator,
        @ApplicationScope scope: CoroutineScope,
    ) = LiveUpdates(
        // Heartbeats come every 25 s.
        client = client.newBuilder().readTimeout(70, TimeUnit.SECONDS).build(),
        account = account.flow,
        foreground = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
            .map { it.isAtLeast(Lifecycle.State.STARTED) },
        scope = scope,
        onChange = coordinator::syncSoon,
    )
}

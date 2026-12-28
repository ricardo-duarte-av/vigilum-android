package pt.aguiarvieira.vigilum.di

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import pt.aguiarvieira.vigilum.BuildConfig
import pt.aguiarvieira.vigilum.account.AccountRepository
import pt.aguiarvieira.vigilum.account.EncryptedTokenStore
import pt.aguiarvieira.vigilum.account.KeystoreSecretBox
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.account.TokenStore
import pt.aguiarvieira.vigilum.auth.SignInManager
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
}

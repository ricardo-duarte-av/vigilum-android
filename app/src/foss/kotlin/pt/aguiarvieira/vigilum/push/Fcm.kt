package pt.aguiarvieira.vigilum.push

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** The FOSS build has no FCM: UnifiedPush or periodic sync. */
object NoFcm : FcmBridge {
    override val projectId: String? = null
    override suspend fun token(): String? = null
}

@Module
@InstallIn(SingletonComponent::class)
object FcmModule {
    @Provides @Singleton
    fun fcm(): FcmBridge = NoFcm
}

package pt.aguiarvieira.vigilum

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import pt.aguiarvieira.vigilum.data.sync.LiveUpdates
import pt.aguiarvieira.vigilum.data.sync.SyncCoordinator
import pt.aguiarvieira.vigilum.push.PushManager
import javax.inject.Inject

@HiltAndroidApp
class VigilumApp : Application(), Configuration.Provider, SingletonImageLoader.Factory {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var syncCoordinator: SyncCoordinator
    @Inject lateinit var imageLoader: ImageLoader
    @Inject lateinit var liveUpdates: LiveUpdates
    @Inject lateinit var push: PushManager

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader

    override fun onCreate() {
        super.onCreate()
        syncCoordinator.start()
        liveUpdates.start()
        push.start()
    }
}

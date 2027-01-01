package tn.villaflow.app.di

import android.content.Context
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.storage
import java.time.Clock
import java.time.ZoneId
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import tn.villaflow.app.BuildConfig
import tn.villaflow.app.data.SupabaseAdvanceRepository
import tn.villaflow.app.data.SupabaseAuthRepository
import tn.villaflow.app.data.SupabaseCashRepository
import tn.villaflow.app.data.SupabaseCategoryRepository
import tn.villaflow.app.data.SupabaseCommentRepository
import tn.villaflow.app.data.SupabaseDeviceRepository
import tn.villaflow.app.data.SupabaseExpenseRepository
import tn.villaflow.app.data.SupabaseNotificationRepository
import tn.villaflow.app.data.SupabasePreparationRepository
import tn.villaflow.app.data.SupabaseReceiptStorage
import tn.villaflow.app.data.SupabaseReleases
import tn.villaflow.app.data.SupabaseStockRepository
import tn.villaflow.app.data.SupabaseVillaRepository
import tn.villaflow.app.data.VillaReader
import tn.villaflow.app.data.local.LocalDatabase
import tn.villaflow.app.data.local.RoomVillaStore
import tn.villaflow.app.data.local.SavedCurrencyChoices
import tn.villaflow.app.data.local.SavedThemeChoices
import tn.villaflow.app.data.local.readEverythingAgain
import tn.villaflow.app.data.receipts.LocalReceiptFiles
import tn.villaflow.app.data.receipts.WorkManagerReceiptQueue
import tn.villaflow.app.data.sync.AndroidConnectivity
import tn.villaflow.app.data.sync.RealtimeSignals
import tn.villaflow.app.data.sync.WorkManagerSender
import tn.villaflow.app.domain.AdvanceRepository
import tn.villaflow.app.domain.AppInstaller
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.BackgroundSender
import tn.villaflow.app.domain.CashRepository
import tn.villaflow.app.domain.CategoryRepository
import tn.villaflow.app.domain.ChangeSignals
import tn.villaflow.app.domain.CommentRepository
import tn.villaflow.app.domain.Connectivity
import tn.villaflow.app.domain.CurrencyChoices
import tn.villaflow.app.domain.DeviceRepository
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.InstalledVersion
import tn.villaflow.app.domain.NotificationRepository
import tn.villaflow.app.domain.PreparationRepository
import tn.villaflow.app.domain.PushTokens
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.ReceiptStorage
import tn.villaflow.app.domain.Releases
import tn.villaflow.app.domain.ReportExports
import tn.villaflow.app.domain.StockRepository
import tn.villaflow.app.domain.ThemeChoices
import tn.villaflow.app.domain.VillaRepository
import tn.villaflow.app.domain.VillaStore
import tn.villaflow.app.export.ReportFiles
import tn.villaflow.app.push.FirebasePushTokens
import tn.villaflow.app.update.AndroidInstaller

@Module
@InstallIn(SingletonComponent::class)
interface AppModule {
    @Binds
    @Singleton
    fun authRepository(repository: SupabaseAuthRepository): AuthRepository

    @Binds
    fun receiptFiles(files: LocalReceiptFiles): ReceiptFiles

    @Binds
    @Singleton
    fun receiptQueue(queue: WorkManagerReceiptQueue): ReceiptQueue

    @Binds
    fun villaStore(store: RoomVillaStore): VillaStore

    @Binds
    fun currencyChoices(choices: SavedCurrencyChoices): CurrencyChoices

    @Binds
    fun themeChoices(choices: SavedThemeChoices): ThemeChoices

    @Binds
    fun connectivity(connectivity: AndroidConnectivity): Connectivity

    @Binds
    fun reportExports(files: ReportFiles): ReportExports

    @Binds
    fun pushTokens(tokens: FirebasePushTokens): PushTokens

    @Binds
    fun appInstaller(installer: AndroidInstaller): AppInstaller

    @Binds
    fun backgroundSender(sender: WorkManagerSender): BackgroundSender

    companion object {
        @Provides
        @Singleton
        fun supabase(): SupabaseClient =
            createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
                // Short delays: what the other member adds must show within seconds of being back online.
                install(Auth) { retryDelay = 3.seconds }
                // Without a session, the server would answer with empty lists instead of a refusal.
                install(Postgrest) { requireValidSession = true }
                // Enough for an update of the app, or a large receipt, on a slow 3G connection.
                install(Storage) { transferTimeout = 5.minutes }
                install(Realtime) { reconnectDelay = 2.seconds }
            }

        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): LocalDatabase = Room
            .databaseBuilder(context, LocalDatabase::class.java, "villa.db")
            .addMigrations(readEverythingAgain)
            .build()

        @Provides
        fun villaReader(client: SupabaseClient): VillaReader = VillaReader(client.postgrest)

        @Provides
        @Singleton
        fun changeSignals(client: SupabaseClient): ChangeSignals = RealtimeSignals(client.realtime)

        @Provides
        fun auth(client: SupabaseClient): Auth = client.auth

        @Provides
        @Singleton
        fun villaRepository(client: SupabaseClient): VillaRepository =
            SupabaseVillaRepository(client.postgrest) { client.auth.currentUserOrNull()?.id }

        @Provides
        @Singleton
        fun expenseRepository(client: SupabaseClient): ExpenseRepository =
            SupabaseExpenseRepository(client.postgrest)

        @Provides
        @Singleton
        fun commentRepository(client: SupabaseClient): CommentRepository =
            SupabaseCommentRepository(client.postgrest)

        @Provides
        @Singleton
        fun notificationRepository(client: SupabaseClient, clock: Clock): NotificationRepository =
            SupabaseNotificationRepository(client.postgrest, clock)

        @Provides
        @Singleton
        fun deviceRepository(client: SupabaseClient): DeviceRepository =
            SupabaseDeviceRepository(client.postgrest)

        @Provides
        @Singleton
        fun cashRepository(client: SupabaseClient): CashRepository = SupabaseCashRepository(client.postgrest)

        @Provides
        @Singleton
        fun advanceRepository(client: SupabaseClient): AdvanceRepository =
            SupabaseAdvanceRepository(client.postgrest)

        @Provides
        @Singleton
        fun categoryRepository(client: SupabaseClient): CategoryRepository =
            SupabaseCategoryRepository(client.postgrest)

        @Provides
        @Singleton
        fun stockRepository(client: SupabaseClient): StockRepository =
            SupabaseStockRepository(client.postgrest)

        @Provides
        @Singleton
        fun preparationRepository(client: SupabaseClient): PreparationRepository =
            SupabasePreparationRepository(client.postgrest)

        @Provides
        @Singleton
        fun receiptStorage(client: SupabaseClient): ReceiptStorage =
            SupabaseReceiptStorage(client.storage, client.postgrest)

        @Provides
        @Singleton
        fun releases(client: SupabaseClient, @ApplicationContext context: Context): Releases =
            SupabaseReleases(client.postgrest, client.storage, context.cacheDir)

        @Provides
        fun installedVersion(): InstalledVersion = InstalledVersion(BuildConfig.VERSION_CODE)

        @Provides
        @Singleton
        fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Business dates follow the villa's time zone, wherever the phone is. */
        @Provides
        fun clock(): Clock = Clock.system(ZoneId.of("Africa/Tunis"))
    }
}

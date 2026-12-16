package tn.villaflow.app.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.storage
import java.time.Clock
import java.time.ZoneId
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import tn.villaflow.app.BuildConfig
import tn.villaflow.app.data.SupabaseAdvanceRepository
import tn.villaflow.app.data.SupabaseAuthRepository
import tn.villaflow.app.data.SupabaseCashRepository
import tn.villaflow.app.data.SupabaseCategoryRepository
import tn.villaflow.app.data.SupabaseExpenseRepository
import tn.villaflow.app.data.SupabaseOperationRepository
import tn.villaflow.app.data.SupabaseReceiptStorage
import tn.villaflow.app.data.SupabaseVillaRepository
import tn.villaflow.app.data.receipts.LocalReceiptFiles
import tn.villaflow.app.data.receipts.WorkManagerReceiptQueue
import tn.villaflow.app.domain.AdvanceRepository
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.CashRepository
import tn.villaflow.app.domain.CategoryRepository
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.OperationRepository
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.ReceiptStorage
import tn.villaflow.app.domain.VillaRepository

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

    companion object {
        @Provides
        @Singleton
        fun supabase(): SupabaseClient =
            createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
                install(Auth)
                install(Postgrest)
                install(Storage)
            }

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
        fun operationRepository(client: SupabaseClient): OperationRepository =
            SupabaseOperationRepository(client.postgrest)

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
        fun receiptStorage(client: SupabaseClient): ReceiptStorage =
            SupabaseReceiptStorage(client.storage, client.postgrest)

        @Provides
        @Singleton
        fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Business dates follow the villa's time zone, wherever the phone is. */
        @Provides
        fun clock(): Clock = Clock.system(ZoneId.of("Africa/Tunis"))
    }
}

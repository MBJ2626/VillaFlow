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
import java.time.Clock
import java.time.ZoneId
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import tn.villaflow.app.BuildConfig
import tn.villaflow.app.data.SupabaseAuthRepository
import tn.villaflow.app.data.SupabaseVillaRepository
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.VillaRepository

@Module
@InstallIn(SingletonComponent::class)
interface AppModule {
    @Binds
    @Singleton
    fun authRepository(repository: SupabaseAuthRepository): AuthRepository

    companion object {
        @Provides
        @Singleton
        fun supabase(): SupabaseClient =
            createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
                install(Auth)
                install(Postgrest)
            }

        @Provides
        fun auth(client: SupabaseClient): Auth = client.auth

        @Provides
        @Singleton
        fun villaRepository(client: SupabaseClient): VillaRepository =
            SupabaseVillaRepository(client.postgrest) { client.auth.currentUserOrNull()?.id }

        @Provides
        @Singleton
        fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Business dates follow the villa's time zone, wherever the phone is. */
        @Provides
        fun clock(): Clock = Clock.system(ZoneId.of("Africa/Tunis"))
    }
}

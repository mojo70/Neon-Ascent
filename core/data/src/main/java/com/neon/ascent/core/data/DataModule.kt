package com.neon.ascent.core.data

import com.neon.ascent.core.data.glucose.DexcomCredentialStore
import com.neon.ascent.core.data.glucose.EncryptedDexcomCredentialStore
import com.neon.ascent.core.data.glucose.EncryptedGlucoseAccountCredentialStore
import com.neon.ascent.core.data.glucose.EncryptedNightscoutCredentialStore
import com.neon.ascent.core.data.glucose.GlucoseAccountCredentialStore
import com.neon.ascent.core.data.glucose.GlucoseAccountRepositoryImpl
import com.neon.ascent.core.data.glucose.GlucoseRepositoryImpl
import com.neon.ascent.core.data.glucose.NightscoutCredentialStore
import com.neon.ascent.core.data.glucose.NightscoutFallbackConfigProvider
import com.neon.ascent.core.data.glucose.StoredNightscoutFallbackConfigProvider
import com.neon.ascent.core.data.repository.AscensionRepositoryImpl
import com.neon.ascent.core.data.repository.BiomarkerRepositoryImpl
import com.neon.ascent.core.data.repository.ChronicleRepositoryImpl
import com.neon.ascent.core.data.repository.DopamineMenuRepositoryImpl
import com.neon.ascent.core.data.repository.InsightProjectionRepositoryImpl
import com.neon.ascent.core.data.repository.LibraryRepositoryImpl
import com.neon.ascent.core.data.repository.ProtocolRepositoryImpl
import com.neon.ascent.core.data.repository.VaultRepositoryImpl
import com.neon.ascent.core.data.repository.WorkoutRepositoryImpl
import com.neon.ascent.core.domain.GoalRepository
import com.neon.ascent.core.domain.SpecialRepository
import com.neon.ascent.core.domain.glucose.GlucoseAccountRepository
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.chronicle.ChronicleRepository
import com.neon.ascent.core.domain.library.repository.LibraryRepository
import com.neon.ascent.core.domain.repository.AscensionRepository
import com.neon.ascent.core.domain.vault.repository.VaultRepository
import com.neon.ascent.core.domain.repository.BiomarkerRepository
import com.neon.ascent.core.domain.repository.DopamineMenuRepository
import com.neon.ascent.core.domain.repository.InsightProjectionRepository
import com.neon.ascent.core.domain.repository.ProtocolRepository
import com.neon.ascent.core.domain.repository.WorkoutRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindGoalRepository(
        goalRepositoryImpl: GoalRepositoryImpl
    ): GoalRepository

    @Binds
    @Singleton
    abstract fun bindSpecialRepository(
        specialRepositoryImpl: SpecialRepositoryImpl
    ): SpecialRepository

    @Binds
    @Singleton
    abstract fun bindAscensionRepository(
        ascensionRepositoryImpl: AscensionRepositoryImpl
    ): AscensionRepository

    @Binds
    @Singleton
    abstract fun bindInsightProjectionRepository(
        insightProjectionRepositoryImpl: InsightProjectionRepositoryImpl
    ): InsightProjectionRepository

    @Binds
    @Singleton
    abstract fun bindDopamineMenuRepository(
        dopamineMenuRepositoryImpl: DopamineMenuRepositoryImpl
    ): DopamineMenuRepository

    @Binds
    @Singleton
    abstract fun bindProtocolRepository(
        protocolRepositoryImpl: ProtocolRepositoryImpl
    ): ProtocolRepository

    @Binds
    @Singleton
    abstract fun bindWorkoutRepository(
        workoutRepositoryImpl: WorkoutRepositoryImpl
    ): WorkoutRepository

    @Binds
    @Singleton
    abstract fun bindBiomarkerRepository(
        biomarkerRepositoryImpl: BiomarkerRepositoryImpl
    ): BiomarkerRepository

    @Binds
    @Singleton
    abstract fun bindChronicleRepository(
        chronicleRepositoryImpl: ChronicleRepositoryImpl
    ): ChronicleRepository

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(
        libraryRepositoryImpl: LibraryRepositoryImpl
    ): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindVaultRepository(
        vaultRepositoryImpl: VaultRepositoryImpl
    ): VaultRepository

    @Binds
    @Singleton
    abstract fun bindDailyOriginRepository(
        dailyOriginRepositoryImpl: com.neon.ascent.core.data.repository.DailyOriginRepositoryImpl
    ): com.neon.ascent.core.domain.chronicle.DailyOriginRepository

    @Binds
    @Singleton
    abstract fun bindDietRepository(
        dietRepositoryImpl: com.neon.ascent.core.data.repository.DietRepositoryImpl
    ): com.neon.ascent.core.domain.repository.DietRepository

    @Binds
    @Singleton
    abstract fun bindSupplementRepository(
        supplementRepositoryImpl: com.neon.ascent.core.data.repository.SupplementRepositoryImpl
    ): com.neon.ascent.core.domain.repository.SupplementRepository

    @Binds
    @Singleton
    abstract fun bindBiohackingProtocolRepository(
        biohackingProtocolRepositoryImpl: com.neon.ascent.core.data.repository.BiohackingProtocolRepositoryImpl
    ): com.neon.ascent.core.domain.repository.BiohackingProtocolRepository

    @Binds
    @Singleton
    abstract fun bindSanctuaryRepository(
        sanctuaryRepositoryImpl: com.neon.ascent.core.data.repository.SanctuaryRepositoryImpl
    ): com.neon.ascent.core.domain.sanctuary.repository.SanctuaryRepository

    @Binds
    @Singleton
    abstract fun bindLabsFocusRepository(
        labsFocusRepositoryImpl: com.neon.ascent.core.data.repository.LabsFocusRepositoryImpl
    ): com.neon.ascent.core.domain.repository.LabsFocusRepository

    @Binds
    @Singleton
    abstract fun bindDexcomCredentialStore(
        encryptedDexcomCredentialStore: EncryptedDexcomCredentialStore
    ): DexcomCredentialStore

    @Binds
    @Singleton
    abstract fun bindNightscoutCredentialStore(
        encryptedNightscoutCredentialStore: EncryptedNightscoutCredentialStore
    ): NightscoutCredentialStore

    @Binds
    @Singleton
    abstract fun bindNightscoutFallbackConfigProvider(
        storedProvider: StoredNightscoutFallbackConfigProvider
    ): NightscoutFallbackConfigProvider

    @Binds
    @Singleton
    abstract fun bindGlucoseRepository(
        glucoseRepositoryImpl: GlucoseRepositoryImpl
    ): GlucoseRepository

    @Binds
    @Singleton
    abstract fun bindGlucoseAccountCredentialStore(
        encryptedStore: EncryptedGlucoseAccountCredentialStore
    ): GlucoseAccountCredentialStore

    @Binds
    @Singleton
    abstract fun bindGlucoseAccountRepository(
        glucoseAccountRepositoryImpl: GlucoseAccountRepositoryImpl
    ): GlucoseAccountRepository
}

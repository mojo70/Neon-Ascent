package com.neon.ascent.core.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.neon.ascent.core.data.glucose.GlucoseAccountDao
import com.neon.ascent.core.data.glucose.GlucoseAccountEntity
import com.neon.ascent.core.data.glucose.GlucoseDao
import com.neon.ascent.core.data.glucose.GlucoseReadingEntity
import com.neon.ascent.core.data.glucose.GlucoseSubjectEntity
import com.neon.ascent.core.data.local.dao.SpecialDao
import com.neon.ascent.core.data.local.dao.GoalDao
import com.neon.ascent.core.data.local.dao.AscensionDao
import com.neon.ascent.core.data.local.dao.OperativeProfileDao
import com.neon.ascent.core.data.local.entity.*
import com.neon.ascent.core.data.local.converter.*
import com.neon.ascent.core.data.local.dao.BiomarkerDao
import com.neon.ascent.core.data.local.migration.MIGRATION_3_4
import com.neon.ascent.core.data.local.migration.MIGRATION_11_12
import com.neon.ascent.core.data.local.migration.MIGRATION_48_49
import com.neon.ascent.core.data.local.migration.MIGRATION_50_51
import com.neon.ascent.core.data.local.migration.MIGRATION_51_52
import com.neon.ascent.core.data.local.migration.MIGRATION_52_53
import com.neon.ascent.core.data.local.migration.MIGRATION_53_54
import com.neon.ascent.core.data.local.dao.DailyVitalRollupDao
import com.neon.ascent.core.data.local.dao.BodySampleDao
import com.neon.ascent.core.data.local.dao.DopamineMenuDao
import com.neon.ascent.core.data.local.dao.InsightDao
import com.neon.ascent.core.data.local.dao.NeuralMemoryDao
import com.neon.ascent.core.data.local.dao.ProtocolDao
import com.neon.ascent.core.data.local.dao.WorkoutDao

import com.neon.ascent.core.data.local.dao.LibraryDao
import com.neon.ascent.core.data.local.dao.VaultDao
import com.neon.ascent.core.data.local.dao.RiteSessionDao
import com.neon.ascent.core.data.local.dao.SelfMapDao
import com.neon.ascent.core.data.local.dao.ReconstitutionDao
import com.neon.ascent.core.data.local.migration.MIGRATION_57_58
import com.neon.ascent.core.data.local.migration.MIGRATION_58_59
import com.neon.ascent.core.data.local.migration.MIGRATION_59_60
import com.neon.ascent.core.data.local.migration.MIGRATION_60_61
import com.neon.ascent.core.data.local.migration.MIGRATION_61_62
import com.neon.ascent.core.data.local.migration.MIGRATION_62_63
import com.neon.ascent.core.data.local.migration.MIGRATION_63_64
import com.neon.ascent.core.data.local.migration.MIGRATION_64_65

import com.neon.ascent.core.data.local.dao.DietDao
import com.neon.ascent.core.data.local.dao.SanctuaryDao
import com.neon.ascent.core.data.local.migration.MIGRATION_65_66
import com.neon.ascent.core.data.local.dao.NeonChargeLabelDao
import com.neon.ascent.core.data.local.entity.NeonChargeLabelEntity
import com.neon.ascent.core.data.local.migration.MIGRATION_68_69
import com.neon.ascent.core.data.local.migration.MIGRATION_69_70
import com.neon.ascent.core.data.local.migration.MIGRATION_70_71
import com.neon.ascent.core.data.local.migration.MIGRATION_71_72
import com.neon.ascent.core.data.local.migration.MIGRATION_72_73

@Database(
    entities = [
        GoalEntity::class,
        SpecialAttributeEntity::class,
        BenchmarkTestEntity::class,
        AscensionDirectiveEntity::class,
        AscensionMissionEntity::class,
        AscensionTaskEntity::class,
        AscensionTaskCompletionEntity::class,
        NeuralLogEntity::class,
        NeuralMemory::class,
        BiometricEventEntity::class,
        ActionEventEntity::class,
        SocraticInsightEntity::class,
        DopamineMenuItemEntity::class,
        ProtocolEntity::class,
        AdaptedProtocolEntity::class,
        WorkoutSessionEntity::class,
        ExerciseDefinitionEntity::class,
        WorkoutLogEntity::class,
        SetLogEntity::class,
        UserWorkoutProfileEntity::class,
        WorkoutRoutineEntity::class,
        RoutineExerciseCrossRef::class,
        WorkoutAugmentEntity::class,
        AugmentExerciseCrossRef::class,
        RoutineAugmentCrossRef::class,
        RoutineSetEntity::class,
        AugmentSetEntity::class,
        ProgressionStateEntity::class,
        ExerciseAccomplishmentsEntity::class,
        BiomarkerSampleEntity::class,
        FuelSnapshotEntity::class,
        ProtocolRepTargetEntity::class,
        ProtocolCycleEntity::class,
        ExerciseMaxEntity::class,
        AugmentActivationEntity::class,
        DailyVitalRollupEntity::class,
        BodySampleEntity::class,
        OperativeProfileEntity::class,
        LibraryBookEntity::class,
        LibraryChapterEntity::class,
        LibraryHighlightEntity::class,
        LibraryQuoteEntity::class,
        VaultAccountEntity::class,
        VaultSnapshotEntity::class,
        VaultWatchlistItemEntity::class,
        RiteSessionEntity::class,
        SelfItemEntity::class,
        EoEEntryEntity::class,
        SelfMapSnapshotEntity::class,
        SelfMapMoodEntryEntity::class,
        SavedReconstitutionEntity::class,
        DeloadWindowEntity::class,
        DietEntity::class,
        SupplementEntity::class,
        BiohackingProtocolEntity::class,
        SanctuaryPassageEntity::class,
        NeonChargeLabelEntity::class,
        NeonChargeCalibrationEntity::class,
        NeonChargeMlSnapshotEntity::class,
        com.neon.ascent.core.data.local.entity.UserRoutineCustomizationEntity::class,
        HeavyExerciseMappingEntity::class,
        GlucoseReadingEntity::class,
        GlucoseSubjectEntity::class,
        GlucoseAccountEntity::class
    ],
    version = 81,
    exportSchema = true
)
@TypeConverters(
    InstantConverter::class,
    LocalDateConverter::class,
    SpecialTypeConverter::class,
    TestTypeConverter::class,
    DataSourceConverter::class,
    StringMapConverter::class,
    SpecialTypeListConverter::class,
    StringListConverter::class,
    LongListConverter::class,
    DopamineCategoryConverter::class,
    EnergyLevelConverter::class,
    SuccessMetricListConverter::class,
    IntListConverter::class,
    SelfMapCategoryConverter::class
)
abstract class NeonAscentDatabase : RoomDatabase() {
    abstract fun goalDao(): GoalDao
    abstract fun specialDao(): SpecialDao
    abstract fun ascensionDao(): AscensionDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun neuralMemoryDao(): NeuralMemoryDao
    abstract fun insightDao(): InsightDao
    abstract fun dopamineMenuDao(): DopamineMenuDao
    abstract fun protocolDao(): ProtocolDao
    abstract fun biomarkerDao(): BiomarkerDao
    abstract fun dailyVitalRollupDao(): DailyVitalRollupDao
    abstract fun bodySampleDao(): BodySampleDao
    abstract fun operativeProfileDao(): OperativeProfileDao
    abstract fun libraryDao(): LibraryDao
    abstract fun vaultDao(): VaultDao
    abstract fun riteSessionDao(): RiteSessionDao
    abstract fun selfMapDao(): SelfMapDao
    abstract fun reconstitutionDao(): ReconstitutionDao
    abstract fun dietDao(): DietDao
    abstract fun supplementDao(): com.neon.ascent.core.data.local.dao.SupplementDao
    abstract fun biohackingProtocolDao(): com.neon.ascent.core.data.local.dao.BiohackingProtocolDao
    abstract fun sanctuaryDao(): SanctuaryDao
    abstract fun neonChargeLabelDao(): NeonChargeLabelDao
    abstract fun glucoseDao(): GlucoseDao
    abstract fun glucoseAccountDao(): GlucoseAccountDao
}

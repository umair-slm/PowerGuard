package com.pixel.powerguard.di

import android.content.Context
import android.content.res.AssetManager
import com.pixel.powerguard.detection.DetectionRulesRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/**
 * Hilt bindings.
 *
 * SettingsRepository / SecurityRepository / EventRepository / GuardState /
 * GuardCoordinator are wired through their own @Inject constructors (Hilt
 * resolves @ApplicationContext automatically), so only the rules repository —
 * which needs a File and an AssetManager that Hilt cannot construct — is
 * provided here.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAssetManager(@ApplicationContext context: Context): AssetManager = context.assets

    @Provides
    @Singleton
    fun provideDetectionRulesFile(@ApplicationContext context: Context): File =
        File(context.filesDir, "detection_rules.json")

    @Provides
    @Singleton
    fun provideDetectionRulesRepository(
        file: File,
        assets: AssetManager,
    ): DetectionRulesRepository = DetectionRulesRepository(file, assets)
}

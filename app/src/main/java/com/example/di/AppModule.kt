package com.example.di

import android.content.Context
import androidx.room.Room
import com.example.data.local.FridayDao
import com.example.data.local.FridayDatabase
import com.example.domain.command.FridayCommand
import com.example.domain.command.impl.AlarmTimerCommand
import com.example.domain.command.impl.AppAgentCommand
import com.example.domain.command.impl.CalendarCommand
import com.example.domain.command.impl.CallContactCommand
import com.example.domain.command.impl.CameraVisionCommand
import com.example.domain.command.impl.ClipboardCommand
import com.example.domain.command.impl.DeviceStatusCommand
import com.example.domain.command.impl.FindMyPhoneCommand
import com.example.domain.command.impl.FlashlightCommand
import com.example.domain.command.impl.HelpCommand
import com.example.domain.command.impl.MediaControlCommand
import com.example.domain.command.impl.NavigationCommand
import com.example.domain.command.impl.NotificationsCommand
import com.example.domain.command.impl.OpenAppCommand
import com.example.domain.command.impl.PersonalMemoryCommand
import com.example.domain.command.impl.ReminderCommand
import com.example.domain.command.impl.RoutineCommand
import com.example.domain.command.impl.ScreenControlCommand
import com.example.domain.command.impl.SendMessageCommand
import com.example.domain.command.impl.SpotifyMusicCommand
import com.example.domain.command.impl.StudyHelperCommand
import com.example.domain.command.impl.SystemSettingsCommand
import com.example.domain.command.impl.TranslateCommand
import com.example.domain.command.impl.VolumeCommand
import com.example.domain.command.impl.WeatherCommand
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideFridayDatabase(
        @ApplicationContext context: Context
    ): FridayDatabase {
        return Room.databaseBuilder(
            context,
            FridayDatabase::class.java,
            "friday_local.db"
        ).fallbackToDestructiveMigration(dropAllTables = true).build()
    }

    @Provides
    @Singleton
    fun provideFridayDao(database: FridayDatabase): FridayDao = database.fridayDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CommandBindingModule {

    // Phase 1 Foundation Commands
    @Binds @IntoSet abstract fun bindOpenAppCommand(impl: OpenAppCommand): FridayCommand
    @Binds @IntoSet abstract fun bindSpotifyMusicCommand(impl: SpotifyMusicCommand): FridayCommand
    @Binds @IntoSet abstract fun bindCallContactCommand(impl: CallContactCommand): FridayCommand
    @Binds @IntoSet abstract fun bindFlashlightCommand(impl: FlashlightCommand): FridayCommand
    @Binds @IntoSet abstract fun bindVolumeCommand(impl: VolumeCommand): FridayCommand
    @Binds @IntoSet abstract fun bindAlarmTimerCommand(impl: AlarmTimerCommand): FridayCommand
    @Binds @IntoSet abstract fun bindDeviceStatusCommand(impl: DeviceStatusCommand): FridayCommand
    @Binds @IntoSet abstract fun bindHelpCommand(impl: HelpCommand): FridayCommand

    // Phase 2 Brain Commands
    @Binds @IntoSet abstract fun bindSendMessageCommand(impl: SendMessageCommand): FridayCommand
    @Binds @IntoSet abstract fun bindNotificationsCommand(impl: NotificationsCommand): FridayCommand
    @Binds @IntoSet abstract fun bindMediaControlCommand(impl: MediaControlCommand): FridayCommand
    @Binds @IntoSet abstract fun bindReminderCommand(impl: ReminderCommand): FridayCommand
    @Binds @IntoSet abstract fun bindCalendarCommand(impl: CalendarCommand): FridayCommand
    @Binds @IntoSet abstract fun bindWeatherCommand(impl: WeatherCommand): FridayCommand
    @Binds @IntoSet abstract fun bindNavigationCommand(impl: NavigationCommand): FridayCommand
    @Binds @IntoSet abstract fun bindPersonalMemoryCommand(impl: PersonalMemoryCommand): FridayCommand

    // Phase 3 Phone Control Commands
    @Binds @IntoSet abstract fun bindScreenControlCommand(impl: ScreenControlCommand): FridayCommand
    @Binds @IntoSet abstract fun bindSystemSettingsCommand(impl: SystemSettingsCommand): FridayCommand
    @Binds @IntoSet abstract fun bindCameraVisionCommand(impl: CameraVisionCommand): FridayCommand
    @Binds @IntoSet abstract fun bindTranslateCommand(impl: TranslateCommand): FridayCommand
    @Binds @IntoSet abstract fun bindClipboardCommand(impl: ClipboardCommand): FridayCommand

    // Phase 4 Smart Commands
    @Binds @IntoSet abstract fun bindRoutineCommand(impl: RoutineCommand): FridayCommand
    @Binds @IntoSet abstract fun bindFindMyPhoneCommand(impl: FindMyPhoneCommand): FridayCommand
    @Binds @IntoSet abstract fun bindStudyHelperCommand(impl: StudyHelperCommand): FridayCommand

    // Phase 5 Polish Commands
    @Binds @IntoSet abstract fun bindAppAgentCommand(impl: AppAgentCommand): FridayCommand
}

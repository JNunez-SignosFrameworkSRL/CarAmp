package com.junior0310.caramp.services

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.repositories.AlbumArtistRepository
import com.junior0310.caramp.services.groove.repositories.AlbumRepository
import com.junior0310.caramp.services.groove.repositories.ArtistRepository
import com.junior0310.caramp.services.groove.repositories.GenreRepository
import com.junior0310.caramp.services.groove.repositories.PlaylistRepository
import com.junior0310.caramp.services.groove.repositories.SongRepository
import com.junior0310.caramp.services.keyboard.KeyboardPrefs
import com.junior0310.caramp.services.radio.RadioQueue
import com.junior0310.caramp.services.remote.RemoteServer
import com.junior0310.caramp.ui.components.ResponsiveGridColumns
import com.junior0310.caramp.ui.components.BrightnessMode
import com.junior0310.caramp.ui.components.VideoScale
import com.junior0310.caramp.ui.components.SpectrumCycle
import com.junior0310.caramp.ui.components.SpectrumShape
import com.junior0310.caramp.ui.icons.FaStyle
import com.junior0310.caramp.ui.theme.ThemeMode
import com.junior0310.caramp.ui.view.HomePage
import com.junior0310.caramp.ui.view.HomePageBottomBarLabelVisibility
import com.junior0310.caramp.ui.view.MediaSource
import com.junior0310.caramp.ui.view.RadioPage
import com.junior0310.caramp.ui.view.YouTubePage
import com.junior0310.caramp.ui.view.NowPlayingButtonShape
import com.junior0310.caramp.ui.view.NowPlayingControlsLayout
import com.junior0310.caramp.ui.view.NowPlayingLyricsLayout
import com.junior0310.caramp.ui.view.NowPlayingView
import com.junior0310.caramp.ui.view.home.ForYou
import com.junior0310.caramp.utils.ImagePreserver
import com.junior0310.caramp.utils.StringListUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.enums.EnumEntries
import kotlin.enums.enumEntries

class Settings(private val core: Core) {
    abstract class Entry<T>(val key: String) {
        private val mutableFlow by lazy {
            MutableStateFlow(getValueInternal())
        }

        val flow get() = mutableFlow.asStateFlow()
        val value get() = getValueInternal()

        fun setValue(value: T) {
            setValueInternal(value)
            mutableFlow.update { getValueInternal() }
        }

        protected abstract fun getValueInternal(): T
        protected abstract fun setValueInternal(value: T)
    }

    inner class BooleanEntry(key: String, val defaultValue: Boolean) : Entry<Boolean>(key) {
        override fun getValueInternal() = getSharedPreferences().getBoolean(key, defaultValue)

        override fun setValueInternal(value: Boolean) = getSharedPreferences().edit {
            putBoolean(key, value)
        }
    }

    inner class IntEntry(key: String, val defaultValue: Int) : Entry<Int>(key) {
        override fun getValueInternal() = getSharedPreferences().getInt(key, defaultValue)

        override fun setValueInternal(value: Int) = getSharedPreferences().edit {
            putInt(key, value)
        }
    }

    inner class FloatEntry(key: String, val defaultValue: Float) : Entry<Float>(key) {
        override fun getValueInternal() = getSharedPreferences().getFloat(key, defaultValue)

        override fun setValueInternal(value: Float) = getSharedPreferences().edit {
            putFloat(key, value)
        }
    }

    inner class NullableStringEntry(key: String) : Entry<String?>(key) {
        override fun getValueInternal() = getSharedPreferences().getString(key, null)

        override fun setValueInternal(value: String?) = getSharedPreferences().edit {
            putString(key, value)
        }
    }

    inner class EnumEntry<T : Enum<T>>(
        key: String,
        private val values: EnumEntries<T>,
        val defaultValue: T,
    ) : Entry<T>(key) {
        override fun getValueInternal() = getSharedPreferences().getString(key, null)
            ?.let { values.find { x -> x.name == it } }
            ?: defaultValue

        override fun setValueInternal(value: T) = getSharedPreferences().edit {
            putString(key, value.name)
        }
    }

    inner class StringSetEntry(
        key: String,
        val defaultValue: Set<String>,
    ) : Entry<Set<String>>(key) {
        override fun getValueInternal() =
            getSharedPreferences().getStringSet(key, null) ?: defaultValue

        override fun setValueInternal(value: Set<String>) = getSharedPreferences().edit {
            putStringSet(key, value)
        }
    }

    inner class EnumSetEntry<T : Enum<T>>(
        key: String,
        values: EnumEntries<T>,
        val defaultValue: Set<T>,
    ) : Entry<Set<T>>(key) {
        private val entries = values.associateBy { it.name }

        override fun getValueInternal() = getSharedPreferences().getString(key, null)
            ?.split(",")
            ?.mapNotNull { entries[it] }
            ?.toSet()
            ?: defaultValue

        override fun setValueInternal(value: Set<T>) = getSharedPreferences().edit {
            putString(key, value.joinToString(",") { it.name })
        }
    }

    // BigCar: default to pure-black (OLED / night driving) and a fixed accent so phone preview
    // matches the car (Material You would pull a different wallpaper color per device).
    val themeMode = EnumEntry("theme_mode", enumEntries<ThemeMode>(), ThemeMode.BLACK)
    val language = NullableStringEntry("language")
    val useMaterialYou = BooleanEntry("material_you", false)
    val lastUsedSongsSortBy = EnumEntry(
        "last_used_song_sort_by",
        enumEntries<SongRepository.SortBy>(),
        SongRepository.SortBy.TITLE,
    )
    val lastUsedSongsSortReverse = BooleanEntry("last_used_song_sort_reverse", false)
    val lastUsedArtistsSortBy = EnumEntry(
        "last_used_artists_sort_by",
        enumEntries<ArtistRepository.SortBy>(),
        ArtistRepository.SortBy.ARTIST_NAME,
    )
    val lastUsedArtistsSortReverse = BooleanEntry("last_used_artists_sort_reverse", false)
    val lastUsedArtistsHorizontalGridColumns = IntEntry(
        "last_used_artists_horizontal_grid_columns",
        ResponsiveGridColumns.DEFAULT_HORIZONTAL_COLUMNS,
    )
    val lastUsedArtistsVerticalGridColumns = IntEntry(
        "last_used_artists_vertical_grid_columns",
        ResponsiveGridColumns.DEFAULT_VERTICAL_COLUMNS,
    )
    val lastUsedAlbumArtistsSortBy = EnumEntry(
        "last_used_album_artists_sort_by",
        enumEntries<AlbumArtistRepository.SortBy>(),
        AlbumArtistRepository.SortBy.ARTIST_NAME,
    )
    val lastUsedAlbumArtistsSortReverse =
        BooleanEntry("last_used_album_artists_sort_reverse", false)
    val lastUsedAlbumArtistsHorizontalGridColumns = IntEntry(
        "last_used_album_artists_horizontal_grid_columns",
        ResponsiveGridColumns.DEFAULT_HORIZONTAL_COLUMNS,
    )
    val lastUsedAlbumArtistsVerticalGridColumns = IntEntry(
        "last_used_album_artists_vertical_grid_columns",
        ResponsiveGridColumns.DEFAULT_VERTICAL_COLUMNS,
    )
    val lastUsedAlbumsSortBy = EnumEntry(
        "last_used_albums_sort_by",
        enumEntries<AlbumRepository.SortBy>(),
        AlbumRepository.SortBy.ALBUM_NAME,
    )
    val lastUsedAlbumsSortReverse = BooleanEntry("last_used_albums_sort_reverse", false)
    val lastUsedAlbumsHorizontalGridColumns = IntEntry(
        "last_used_albums_horizontal_grid_columns",
        ResponsiveGridColumns.DEFAULT_HORIZONTAL_COLUMNS,
    )
    val lastUsedAlbumsVerticalGridColumns = IntEntry(
        "last_used_albums_vertical_grid_columns",
        ResponsiveGridColumns.DEFAULT_VERTICAL_COLUMNS,
    )
    val lastUsedGenresSortBy = EnumEntry(
        "last_used_genres_sort_by",
        enumEntries<GenreRepository.SortBy>(),
        GenreRepository.SortBy.GENRE,
    )
    val lastUsedGenresSortReverse = BooleanEntry("last_used_genres_sort_reverse", false)
    val lastUsedGenresHorizontalGridColumns = IntEntry(
        "last_used_genres_horizontal_grid_columns",
        ResponsiveGridColumns.DEFAULT_HORIZONTAL_COLUMNS,
    )
    val lastUsedGenresVerticalGridColumns = IntEntry(
        "last_used_genres_vertical_grid_columns",
        ResponsiveGridColumns.DEFAULT_VERTICAL_COLUMNS,
    )
    val lastUsedBrowserSortBy = EnumEntry(
        "last_used_folder_sort_by",
        enumEntries<SongRepository.SortBy>(),
        SongRepository.SortBy.FILENAME,
    )
    val lastUsedBrowserSortReverse = BooleanEntry("last_used_folder_sort_reverse", false)
    val lastUsedBrowserPath = NullableStringEntry("last_used_folder_path")
    val lastUsedPlaylistsSortBy = EnumEntry(
        "last_used_playlists_sort_by",
        enumEntries<PlaylistRepository.SortBy>(),
        PlaylistRepository.SortBy.CUSTOM,
    )
    val lastUsedPlaylistsSortReverse = BooleanEntry("last_used_playlists_sort_reverse", false)
    // BigCar: Listas as rows (true) or as a grid of covers.
    val playlistsAsRows = BooleanEntry("playlists_as_rows", false)
    val lastUsedPlaylistsHorizontalGridColumns = IntEntry(
        "last_used_playlists_horizontal_grid_columns",
        ResponsiveGridColumns.DEFAULT_HORIZONTAL_COLUMNS,
    )
    val lastUsedPlaylistsVerticalGridColumns = IntEntry(
        "last_used_playlists_vertical_grid_columns",
        ResponsiveGridColumns.DEFAULT_VERTICAL_COLUMNS,
    )
    val lastUsedPlaylistSongsSortBy = EnumEntry(
        "last_used_playlist_songs_sort_by",
        enumEntries<SongRepository.SortBy>(),
        SongRepository.SortBy.CUSTOM,
    )
    val lastUsedPlaylistSongsSortReverse =
        BooleanEntry("last_used_playlist_songs_sort_reverse", false)
    val lastUsedAlbumSongsSortBy = EnumEntry(
        "last_used_album_songs_sort_by",
        enumEntries<SongRepository.SortBy>(),
        SongRepository.SortBy.TRACK_NUMBER,
    )
    val lastUsedAlbumSongsSortReverse = BooleanEntry("last_used_album_songs_sort_reverse", false)
    val lastUsedTreePathSortBy = EnumEntry(
        "last_used_tree_path_sort_by",
        enumEntries<StringListUtils.SortBy>(),
        StringListUtils.SortBy.NAME,
    )
    val lastUsedTreePathSortReverse = BooleanEntry("last_used_tree_path_sort_reverse", false)
    val lastUsedFoldersSortBy = EnumEntry(
        "last_used_folders_sort_by",
        enumEntries<StringListUtils.SortBy>(),
        StringListUtils.SortBy.NAME,
    )
    val lastUsedFoldersSortReverse = BooleanEntry("last_used_folders_sort_reverse", false)
    val lastUsedFoldersHorizontalGridColumns = IntEntry(
        "last_used_folders_horizontal_grid_columns",
        ResponsiveGridColumns.DEFAULT_HORIZONTAL_COLUMNS,
    )
    val lastUsedFoldersVerticalGridColumns = IntEntry(
        "last_used_folders_vertical_grid_columns",
        ResponsiveGridColumns.DEFAULT_VERTICAL_COLUMNS,
    )
    val lastDisabledTreePaths = StringSetEntry("last_disabled_tree_paths", emptySet())
    // BigCar: folder open in the Tree tab browser, relative to the library root ("a/b/c").
    val treeBrowserPath = NullableStringEntry("tree_browser_path")
    // BigCar: pending-fixes changes not uploaded yet (JSON list; see services/PendingFixes.kt).
    val pendingFixesQueue = NullableStringEntry("pending_fixes_queue")
    val previousSongQueue = object : Entry<RadioQueue.Serialized?>("previous_song_queue") {
        override fun getValueInternal() = getSharedPreferences().getString(key, null)?.let {
            RadioQueue.Serialized.parse(it)
        }

        override fun setValueInternal(value: RadioQueue.Serialized?) =
            getSharedPreferences().edit {
                putString(key, value?.serialize())
            }
    }
    val lastHomeTab = EnumEntry("home_last_page", enumEntries<HomePage>(), HomePage.Songs)
    // BigCar: on launch, open the now-playing screen with the restored last song + position.
    val openPlayerOnStartup = BooleanEntry("open_player_on_startup", true)
    // BigCar: on launch, resume PLAYING the last song from where it left off.
    val resumeOnStartup = BooleanEntry("resume_on_startup", true)
    val songsFilterPattern = NullableStringEntry("songs_filter_pattern")
    val minSongDuration = IntEntry("min_song_duration", 0)
    // BigCar: when false, the library loads instantly from the cache on startup (no filesystem scan).
    // New/removed files are then only picked up via a manual Rescan. When true, scans every startup.
    val scanOnStartup = BooleanEntry("scan_on_startup", false)
    // BigCar: on by default (key renamed so it reaches everyone): look for a new release in the
    // Nextcloud folder on startup.
    val checkForUpdates = BooleanEntry("check_for_updates_v2", true)
    // BigCar: on by default: volume rises on play (from silence) and falls on pause.
    val fadePlayback = BooleanEntry("fade_playback", true)
    val requireAudioFocus = BooleanEntry("require_audio_focus", true)
    val ignoreAudioFocusLoss = BooleanEntry("ignore_audio_focus_loss", false)
    val playOnHeadphonesConnect = BooleanEntry("play_on_headphones_connect", false)
    val pauseOnHeadphonesDisconnect = BooleanEntry("pause_on_headphones_disconnect", true)
    val primaryColor = NullableStringEntry("primary_color")
    val fadePlaybackDuration = FloatEntry("fade_playback_duration", 2f)
    // BigCar: only a few tabs on by default so the rail is not crowded (Suggested, Albums and
    // Artists were also on); the user can turn any of them back on in the tab picker.
    val homeTabs = EnumSetEntry(
        "home_tabs",
        enumEntries<HomePage>(),
        // In this order on the rail (the set keeps it; the tab picker appends what the user checks).
        setOf(
            HomePage.Tree,
            HomePage.Folders,
            HomePage.Songs,
            HomePage.Favorites,
            HomePage.Playlists,
        ),
    )
    // BigCar: whether the Lists tab was already added once to a customized rail (see addListsTab).
    private val listsTabAdded = BooleanEntry("home_tabs_lists_added", false)

    /** BigCar: puts the Lists tab on a rail customized before it was a default; only once, so it can be turned off. */
    fun addListsTab() {
        if (listsTabAdded.value) return
        listsTabAdded.setValue(true)
        val tabs = homeTabs.value
        if (HomePage.Playlists !in tabs && tabs.size < 8) homeTabs.setValue(tabs + HomePage.Playlists)
    }

    // BigCar: the media source Home shows (Local library, YouTube...), picked from the rail's first
    // button. Each source remembers its own last tab: Local uses lastHomeTab, YouTube this one.
    val mediaSource = EnumEntry("media_source", enumEntries<MediaSource>(), MediaSource.Local)
    val lastYouTubeTab = EnumEntry("youtube_last_page", enumEntries<YouTubePage>(), YouTubePage.Search)
    // BigCar: what a YouTube search looks for (videos, YouTube Music songs, playlists, albums).
    val youtubeSearchKind = EnumEntry(
        "youtube_search_kind",
        enumEntries<com.junior0310.caramp.services.youtube.NewPipeSource.SearchKind>(),
        com.junior0310.caramp.services.youtube.NewPipeSource.SearchKind.Videos,
    )
    // BigCar: SoundCloud source: its last tab (same tabs as YouTube) and search kind (tracks / playlists).
    val lastSoundCloudTab = EnumEntry("soundcloud_last_page", enumEntries<YouTubePage>(), YouTubePage.Search)
    val soundcloudSearchKind = EnumEntry(
        "soundcloud_search_kind",
        enumEntries<com.junior0310.caramp.services.youtube.NewPipeSource.SearchKind>(),
        com.junior0310.caramp.services.youtube.NewPipeSource.SearchKind.Songs,
    )
    // BigCar: Settings -> Navegación: show the rail's "Nav" button, and which navigation apps it
    // offers (one: opens it directly; both: asks). Only installed apps count.
    val navButton = BooleanEntry("nav_button", true)
    val navApps = EnumSetEntry(
        "nav_apps",
        enumEntries<com.junior0310.caramp.ui.view.NavApps.App>(),
        setOf(com.junior0310.caramp.ui.view.NavApps.App.Waze, com.junior0310.caramp.ui.view.NavApps.App.GoogleMaps),
    )
    // BigCar: last tab of the internet radio source.
    val lastRadioTab = EnumEntry("radio_last_page", enumEntries<RadioPage>(), RadioPage.Explore)

    // BigCar: internet radio country filter. null = automatic (the phone's country),
    // Stations.WORLDWIDE = no filter, otherwise an ISO 3166-1 code ("DO").
    val radioCountry = NullableStringEntry("radio_country")
    val homePageBottomBarLabelVisibility = EnumEntry(
        "home_page_bottom_bar_label_visibility",
        enumEntries<HomePageBottomBarLabelVisibility>(),
        HomePageBottomBarLabelVisibility.ALWAYS_VISIBLE,
    )
    val forYouContents = EnumSetEntry(
        "for_you_contents",
        enumEntries<ForYou>(),
        setOf(ForYou.Albums, ForYou.Artists),
    )
    val blacklistFolders = StringSetEntry("blacklist_folders", emptySet())
    val whitelistFolders = StringSetEntry("whitelist_folders", emptySet())
    val readIntroductoryMessage = BooleanEntry("introductory_message", false)
    val nowPlayingAdditionalInfo = BooleanEntry("show_now_playing_additional_info", true)
    val nowPlayingSeekControls = BooleanEntry("enable_seek_controls", false)
    val seekBackDuration = IntEntry("seek_back_duration", 15)
    val seekForwardDuration = IntEntry("seek_back_duration", 30)
    val miniPlayerTrackControls = BooleanEntry("mini_player_extended_controls", false)
    val miniPlayerSeekControls = BooleanEntry("mini_player_seek_controls", false)
    val fontFamily = NullableStringEntry("font_family")
    // BigCar: Poweramp-style Prev - Play/Pause(center) - Next.
    val nowPlayingControlsLayout = EnumEntry(
        "now_playing_controls_layout",
        enumEntries<NowPlayingControlsLayout>(),
        NowPlayingControlsLayout.Traditional,
    )
    val showUpdateToast = BooleanEntry("show_update_toast", true)
    val fontScale = FloatEntry("font_scale", 1f)
    // BigCar: size of the thumbnails in the song lists (library, radio, YouTube), 0.5–1.5.
    val listThumbnailScale = FloatEntry("list_thumbnail_scale", 1f)
    val contentScale = FloatEntry("content_scale", 1f)
    // BigCar: extra scale for the 5 main playback buttons, on top of content scale.
    val controlsScale = FloatEntry("controls_scale", 1f)
    // BigCar: base size of the Now Playing song title (long titles still shrink to fit 2 lines).
    val nowPlayingTitleScale = FloatEntry("now_playing_title_scale", 1f)
    // BigCar: circles (default) or shorter rounded rectangles for the main playback buttons.
    val nowPlayingButtonShape = EnumEntry(
        "now_playing_button_shape",
        enumEntries<NowPlayingButtonShape>(),
        NowPlayingButtonShape.Circle,
    )
    val nowPlayingLyricsLayout = EnumEntry(
        "now_playing_lyrics_layout",
        enumEntries<NowPlayingLyricsLayout>(),
        NowPlayingLyricsLayout.ReplaceArtwork,
    )
    val artistTagSeparators = StringSetEntry("artist_tag_separators", setOf(";", "/", ",", "+"))
    val genreTagSeparators = StringSetEntry("genre_tag_separators", setOf(";", "/", ",", "+"))
    val miniPlayerTextMarquee = BooleanEntry("mini_player_text_marquee", true)
    val mediaFolders = object : Entry<Set<Uri>>("media_folders") {
        override fun getValueInternal() = getSharedPreferences().getStringSet(key, null)
            ?.map { Uri.parse(it) }
            ?.toSet()
            ?: emptySet()

        override fun setValueInternal(value: Set<Uri>) =
            getSharedPreferences().edit {
                putStringSet(key, value.map { it.toString() }.toSet())
            }
    }
    val artworkQuality = EnumEntry(
        "artwork_quality",
        enumEntries<ImagePreserver.Quality>(),
        ImagePreserver.Quality.Medium,
    )
    val useMetaphony = BooleanEntry("use_metaphony", true)
    // BigCar: show the real-time spectrum visualizer over the now-playing artwork.
    val nowPlayingSpectrum = BooleanEntry("now_playing_spectrum", true)
    // BigCar: with the spectrum on, show only it (no cover or video) across the whole picture area.
    val nowPlayingSpectrumOnly = BooleanEntry("now_playing_spectrum_only", false)
    // BigCar: now-playing artwork/spectrum layout (Normal / Image+Spectrum / Only spectrum).
    val nowPlayingView = EnumEntry(
        "now_playing_view",
        enumEntries<NowPlayingView>(),
        NowPlayingView.Normal,
    )
    // BigCar: last fullscreen view used, restored when re-entering fullscreen.
    val lastFullscreenView = EnumEntry(
        "last_fullscreen_view",
        enumEntries<NowPlayingView>(),
        NowPlayingView.OnlySpectrum,
    )
    // BigCar: FontAwesome icon style family for all in-app icons (live-switchable).
    // Default Regular, not Thin — hairline icons are near-invisible on the car's low-density panel.
    val iconStyle = EnumEntry("icon_style", enumEntries<FaStyle>(), FaStyle.Regular)
    // BigCar: spectrum color style (index into SPECTRUM_STYLE_NAMES) + how it cycles.
    val spectrumStyle = IntEntry("spectrum_style", 1)
    val spectrumCycle = EnumEntry(
        "spectrum_cycle",
        enumEntries<SpectrumCycle>(),
        SpectrumCycle.Off,
    )
    // BigCar: interval (seconds) for the "Per time" spectrum-style cycle.
    val spectrumCycleSeconds = IntEntry("spectrum_cycle_seconds", 20)
    // BigCar: number of spectrum bars (fewer = wider bars).
    val spectrumBarCount = IntEntry("spectrum_bar_count", 48)
    // BigCar: rounded (true) vs squared (false) spectrum bar tops.
    val spectrumBarsRounded = BooleanEntry("spectrum_bars_rounded", true)
    // BigCar: spectrum sensitivity/gain (0.5..3.0), peak-hold caps, and center/mirror mode.
    val spectrumGain = FloatEntry("spectrum_gain", 1f)
    val spectrumPeakHold = BooleanEntry("spectrum_peak_hold", false)
    // BigCar: MirrorV = reflect top/bottom (vertical). MirrorH = reflect left/right (frequency axis).
    val spectrumMirror = BooleanEntry("spectrum_mirror", false)
    val spectrumMirrorH = BooleanEntry("spectrum_mirror_h", false)
    // BigCar: random show — periodically randomizes style, bar count and mirror.
    val spectrumRandom = BooleanEntry("spectrum_random", false)
    // BigCar: draw the spectrum as a connected wave line instead of bars. Superseded by
    // spectrumShape (Wave is one of the shapes); still read so an old "Wave on" shows as Wave
    // until a shape is picked, which turns it off.
    val spectrumWave = BooleanEntry("spectrum_wave", false)
    // BigCar: spectrum shape (Bars, Wave, Neon glow, ...), independent of the color palette.
    val spectrumShape = EnumEntry("spectrum_shape", enumEntries<SpectrumShape>(), SpectrumShape.Bars)
    // BigCar: bottom gap (dp) for the fullscreen settings drawer so it clears the car's
    // bottom OS control strip; user-adjustable with live preview.
    // BigCar: 140 leaves room for the car climate panel; a TV has no such panel (0).
    val fullscreenBottomGap = IntEntry(
        "fullscreen_bottom_gap",
        if (RemoteServer.isTelevision(core.applicationContext)) 0 else 140,
    )
    // BigCar: app software volume (0..1) — attenuates our own audio, works even where the
    // head-unit hardware volume (STREAM_MUSIC) doesn't respond. This is the volume-bar value.
    val appVolume = FloatEntry("app_volume", 1f)

    // BigCar: start low (StartVolume): on app start or screen on after 10+ min off.
    val startVolumeEnabled = BooleanEntry("start_volume_enabled", true)
    val startVolume = FloatEntry("start_volume", 0.3f)

    // BigCar: seconds a tap on the volume or brightness bar takes to reach the new level; 0 = at once.
    val volumeTapDuration = FloatEntry("volume_tap_duration", 2f)
    // BigCar: bass boost strength (0..1000; 0 = off), applied via android.media.audiofx.BassBoost.
    val bassBoost = IntEntry("bass_boost", 0)
    // BigCar: crossfade between tracks — overlap + fade over N seconds (0 = off).
    val crossfade = BooleanEntry("crossfade", false)
    val crossfadeDuration = IntEntry("crossfade_duration", 6)
    // BigCar: skip leading/trailing silence in songs (decodes to find real audio bounds).
    val skipSilence = BooleanEntry("skip_silence", true)
    // BigCar: show a vertical media-volume bar on the left edge of the now-playing screen.
    val nowPlayingVolumeBar = BooleanEntry("now_playing_volume_bar", true)
    // BigCar: right-edge brightness bar (night driving) + what it controls: App = window backlight
    // (floored) + in-app dim overlay, restored outside the app; Screen = the unit's system brightness.
    val nowPlayingBrightnessBar = BooleanEntry("now_playing_brightness_bar", true)
    val brightnessMode = EnumEntry(
        "brightness_mode",
        enumEntries<BrightnessMode>(),
        BrightnessMode.App,
    )
    val appBrightness = FloatEntry("app_brightness", 1f)
    // BigCar: automatic brightness by time of day (services/BrightnessSchedule.kt): on/off, the
    // times with their level ("07:00=100,16:00=70,19:00=30"; null = that default) and the last
    // applied occurrence (so a restart doesn't undo a manual change).
    val brightnessSchedule = BooleanEntry("brightness_schedule", false)
    val brightnessScheduleSlots = NullableStringEntry("brightness_schedule_slots")
    val brightnessScheduleApplied = NullableStringEntry("brightness_schedule_applied")
    // BigCar: downloads of YouTube / SoundCloud songs: the last folder (a SAF document uri with a
    // persisted write grant) and the last kind chosen, preselected in the next download.
    val downloadFolder = NullableStringEntry("download_folder")
    val downloadKind = EnumEntry(
        "download_kind",
        enumEntries<com.junior0310.caramp.services.download.Downloads.Kind>(),
        com.junior0310.caramp.services.download.Downloads.Kind.Audio,
    )
    // BigCar: render the picture for video files (music videos) instead of album art.
    val showVideo = BooleanEntry("show_video", true)
    // BigCar: fullscreen video scaling (Fit = letterbox, Fill = crop to the screen).
    val videoScale = EnumEntry("video_scale", enumEntries<VideoScale>(), VideoScale.Fit)
    // BigCar: floating play controls over other apps (Waze) while music plays and CarAmp is hidden.
    val floatingControls = BooleanEntry("floating_controls", false)
    val floatingControlsX = IntEntry("floating_controls_x", -1)
    val floatingControlsY = IntEntry("floating_controls_y", -1)
    val gaplessPlayback = BooleanEntry("gapless_playback", true)
    val caseSensitiveSorting = BooleanEntry("case_sensitive_sorting", false)
    val lyricsKeepScreenAwake = BooleanEntry("lyrics_keep_screen_awake", true)
    // BigCar: CarAmp keyboard (IME). Same keys the keyboard service reads via KeyboardPrefs.
    val keyboardKeyHeight = IntEntry(KeyboardPrefs.KEY_HEIGHT, KeyboardPrefs.DEFAULT_KEY_HEIGHT)
    val keyboardTextSize = IntEntry(KeyboardPrefs.TEXT_SIZE, KeyboardPrefs.DEFAULT_TEXT_SIZE)
    val keyboardVibrate = BooleanEntry(KeyboardPrefs.VIBRATE, KeyboardPrefs.DEFAULT_VIBRATE)
    // BigCar: phone remote control. remoteServer = let phones on the same Wi-Fi control this device
    // (on by default on a TV, off elsewhere). The rest is internal state: this device's id, the
    // tokens of paired phones (box side) and the boxes this phone paired with (phone side).
    val remoteServer = BooleanEntry("remote_server", RemoteServer.isTelevision(core.applicationContext))
    // BigCar: main switch of Settings -> Control remoto. Off: no server, no link to a box, and
    // "Reproducir en TV" leaves Now Playing's menu.
    val remoteControl = BooleanEntry("remote_control", true)
    val remoteDeviceId = NullableStringEntry("remote_device_id")
    val remoteTokens = NullableStringEntry("remote_tokens")
    val remotePaired = NullableStringEntry("remote_paired")
    val remoteLastDevice = NullableStringEntry("remote_last_device")

    private fun getSharedPreferences() = core.applicationContext
        .getSharedPreferences("settings", Context.MODE_PRIVATE)
}

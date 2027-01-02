package com.example.data

object SampleData {
    private const val DAY_MS = 86_400_000L

    val papaoutaiLyrics: List<LyricLine> = listOf(
        LyricLine(
            id = "p_1",
            startMs = 0L,
            endMs = 4_000L,
            originalText = "Dites-moi d'où il vient",
            englishText = "Tell me where he comes from"
        ),
        LyricLine(
            id = "p_2",
            startMs = 4_000L,
            endMs = 8_000L,
            originalText = "Enfin je saurai où je vais",
            englishText = "Finally I will know where I am going"
        ),
        LyricLine(
            id = "p_3",
            startMs = 8_000L,
            endMs = 12_000L,
            originalText = "Maman dit que lorsqu'on cherche bien",
            englishText = "Mom says when you look closely"
        ),
        LyricLine(
            id = "p_4",
            startMs = 12_000L,
            endMs = 16_000L,
            originalText = "On finit toujours par trouver",
            englishText = "You always end up finding"
        ),
        LyricLine(
            id = "p_5",
            startMs = 16_000L,
            endMs = 21_000L,
            originalText = "Elle dit qu'il n'est jamais très loin",
            englishText = "She says he is never very far"
        ),
        LyricLine(
            id = "p_6",
            startMs = 21_000L,
            endMs = 26_000L,
            originalText = "Qu'il part très souvent travailler",
            englishText = "That he often leaves to go to work"
        ),
        LyricLine(
            id = "p_7",
            startMs = 26_000L,
            endMs = 31_000L,
            originalText = "Maman dit travailler c'est bien",
            englishText = "Mom says working is good"
        ),
        LyricLine(
            id = "p_8",
            startMs = 31_000L,
            endMs = 36_000L,
            originalText = "Bien mieux qu'être mal accompagné",
            englishText = "Much better than being in bad company"
        ),
        LyricLine(
            id = "p_9",
            startMs = 36_000L,
            endMs = 42_000L,
            originalText = "Où est ton papa ?",
            englishText = "Where is your dad?"
        ),
        LyricLine(
            id = "p_10",
            startMs = 42_000L,
            endMs = 48_000L,
            originalText = "Dis-moi où est ton papa ?",
            englishText = "Tell me where is your dad?"
        )
    )

    val findingMyWayLyrics: List<LyricLine> = listOf(
        LyricLine(
            id = "f_1",
            startMs = 12_000L,
            endMs = 16_000L,
            originalText = "City lights are calling me",
            englishText = "City lights are calling me"
        ),
        LyricLine(
            id = "f_2",
            startMs = 16_000L,
            endMs = 21_000L,
            originalText = "I am finding my way home",
            englishText = "I am finding my way home"
        ),
        LyricLine(
            id = "f_3",
            startMs = 21_000L,
            endMs = 25_000L,
            originalText = "Every road leads back to you",
            englishText = "Every road leads back to you"
        ),
        LyricLine(
            id = "f_4",
            startMs = 25_000L,
            endMs = 29_000L,
            originalText = "And I will not let go",
            englishText = "And I will not let go"
        ),
        LyricLine(
            id = "f_5",
            startMs = 29_000L,
            endMs = 34_000L,
            originalText = "Underneath the quiet sky",
            englishText = "Underneath the quiet sky"
        ),
        LyricLine(
            id = "f_6",
            startMs = 34_000L,
            endMs = 39_000L,
            originalText = "We can start again tonight",
            englishText = "We can start again tonight"
        ),
        LyricLine(
            id = "f_7",
            startMs = 39_000L,
            endMs = 45_000L,
            originalText = "Holding on until the dawn",
            englishText = "Holding on until the dawn"
        ),
        LyricLine(
            id = "f_8",
            startMs = 45_000L,
            endMs = 51_000L,
            originalText = "I am finding my way home",
            englishText = "I am finding my way home"
        )
    )

    val nightDriveLyrics: List<LyricLine> = listOf(
        LyricLine(
            id = "n_1",
            startMs = 8_000L,
            endMs = 13_000L,
            originalText = "Windows down on the empty road",
            englishText = "Windows down on the empty road"
        ),
        LyricLine(
            id = "n_2",
            startMs = 13_000L,
            endMs = 18_000L,
            originalText = "Streetlights fade as we move slow",
            englishText = "Streetlights fade as we move slow"
        ),
        LyricLine(
            id = "n_3",
            startMs = 18_000L,
            endMs = 24_000L,
            originalText = "Radio humming softly in the dark",
            englishText = "Radio humming softly in the dark"
        ),
        LyricLine(
            id = "n_4",
            startMs = 24_000L,
            endMs = 30_000L,
            originalText = "Every mile feels like a fresh start",
            englishText = "Every mile feels like a fresh start"
        ),
        LyricLine(
            id = "n_5",
            startMs = 30_000L,
            endMs = 36_000L,
            originalText = "Chasing silver clouds past midnight",
            englishText = "Chasing silver clouds past midnight"
        ),
        LyricLine(
            id = "n_6",
            startMs = 36_000L,
            endMs = 42_000L,
            originalText = "We do not need to know the way",
            englishText = "We do not need to know the way"
        )
    )

    data class SampleAudioOption(
        val fileName: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val sampleLyrics: List<LyricLine>
    )

    val sampleAudioOptions: List<SampleAudioOption> = listOf(
        SampleAudioOption(
            fileName = "Papaoutai.mp3",
            title = "Papaoutai",
            artist = "Stromae",
            durationMs = 120_000L,
            sampleLyrics = papaoutaiLyrics
        ),
        SampleAudioOption(
            fileName = "Finding My Way.mp3",
            title = "Finding My Way",
            artist = "",
            durationMs = 120_000L,
            sampleLyrics = findingMyWayLyrics
        ),
        SampleAudioOption(
            fileName = "Night Drive.mp3",
            title = "Night Drive",
            artist = "",
            durationMs = 110_000L,
            sampleLyrics = nightDriveLyrics
        )
    )

    fun initialProjects(nowMs: Long = System.currentTimeMillis()): List<VideoProject> = listOf(
        VideoProject(
            id = "sample_papaoutai",
            title = "Papaoutai",
            artist = "Stromae",
            localAudioPath = "",
            durationMs = 120_000L,
            status = ProjectStatus.EXPORTED,
            createdAt = nowMs,
            updatedAt = nowMs,
            lyrics = papaoutaiLyrics,
            originalLyrics = papaoutaiLyrics,
            trimStartMs = 42_000L,
            trimEndMs = 89_000L,
            videoStyle = VideoStyle.PLUS_JAKARTA_SANS,
            waveform = buildDefaultWaveform(120_000L, 64)
        ),
        VideoProject(
            id = "sample_finding_my_way",
            title = "Finding My Way",
            artist = "",
            localAudioPath = "",
            durationMs = 120_000L,
            status = ProjectStatus.NEEDS_CHECKING,
            createdAt = nowMs - DAY_MS,
            updatedAt = nowMs - DAY_MS,
            lyrics = findingMyWayLyrics,
            originalLyrics = findingMyWayLyrics,
            trimStartMs = 42_000L,
            trimEndMs = 89_000L,
            videoStyle = VideoStyle.PLUS_JAKARTA_SANS,
            waveform = buildDefaultWaveform(120_000L, 64)
        ),
        VideoProject(
            id = "sample_night_drive",
            title = "Night Drive",
            artist = "",
            localAudioPath = "",
            durationMs = 110_000L,
            status = ProjectStatus.EXPORTED,
            createdAt = nowMs - (7 * DAY_MS),
            updatedAt = nowMs - (7 * DAY_MS),
            lyrics = nightDriveLyrics,
            originalLyrics = nightDriveLyrics,
            trimStartMs = 18_000L,
            trimEndMs = 60_000L,
            videoStyle = VideoStyle.PLUS_JAKARTA_SANS,
            waveform = buildDefaultWaveform(110_000L, 64)
        )
    )

    fun lyricsForTitle(title: String): List<LyricLine> {
        val lower = title.lowercase()
        return when {
            "papa" in lower -> papaoutaiLyrics
            "night" in lower -> nightDriveLyrics
            else -> findingMyWayLyrics
        }.map { it.copy(id = java.util.UUID.randomUUID().toString()) }
    }
}

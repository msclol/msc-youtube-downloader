package com.msc.ytdownloader.job;

import java.nio.file.Path;
import java.time.Instant;

import com.msc.ytdownloader.ytdlp.DownloadTarget;
import com.msc.ytdownloader.ytdlp.FormatOptions;

/** Publié quand un téléchargement se termine (réussi ou en échec, pas annulé). */
public record JobFinishedEvent(
        DownloadTarget target,
        String title,
        String thumbnailUrl,
        FormatOptions options,
        JobStatus status,
        Path file,
        String error,
        Instant startedAt) {
}

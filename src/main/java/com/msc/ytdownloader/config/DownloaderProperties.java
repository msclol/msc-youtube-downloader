package com.msc.ytdownloader.config;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Réglages de l'application (section {@code downloader} de application.yml).
 *
 * @param ytDlp       nom ou chemin de l'exécutable yt-dlp
 * @param ffmpeg      nom ou chemin de l'exécutable ffmpeg
 * @param downloadDir dossier de destination des fichiers
 */
@ConfigurationProperties("downloader")
public record DownloaderProperties(
        @DefaultValue("yt-dlp") String ytDlp,
        @DefaultValue("ffmpeg") String ffmpeg,
        Path downloadDir) {

    public DownloaderProperties {
        if (downloadDir == null) {
            downloadDir = Path.of(System.getProperty("user.home"), "Downloads", "MSC-Downloader");
        }
    }
}

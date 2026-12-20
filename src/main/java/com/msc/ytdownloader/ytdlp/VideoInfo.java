package com.msc.ytdownloader.ytdlp;

/** Informations de base sur une vidéo, lues avant le téléchargement. */
public record VideoInfo(
        String id,
        String title,
        String uploader,
        Long durationSeconds,
        String thumbnailUrl,
        String webpageUrl,
        String site) {
}

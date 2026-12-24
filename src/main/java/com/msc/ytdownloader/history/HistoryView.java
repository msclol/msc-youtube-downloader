package com.msc.ytdownloader.history;

import java.time.Instant;

import com.msc.ytdownloader.ytdlp.FormatOptions;

/**
 * Une ligne de l'historique, telle qu'envoyée à la page web.
 *
 * @param fileExists le fichier est toujours là (il a pu être déplacé ou supprimé depuis)
 */
public record HistoryView(
        Long id,
        String url,
        Integer playlistItem,
        String folder,
        String title,
        String thumbnailUrl,
        FormatOptions options,
        String status,
        String fileName,
        Long fileSize,
        boolean fileExists,
        String error,
        Instant finishedAt) {
}

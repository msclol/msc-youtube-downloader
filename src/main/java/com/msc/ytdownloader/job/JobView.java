package com.msc.ytdownloader.job;

import java.time.Instant;

import com.msc.ytdownloader.ytdlp.FormatOptions;

/**
 * État d'un téléchargement, tel qu'envoyé à la page web.
 *
 * @param folder   sous-dossier de destination (nom de la playlist), ou {@code null}
 * @param part     numéro du flux en cours : une vidéo arrive souvent en deux flux (image, puis son)
 * @param percent  avancement du flux en cours (0 à 100), ou -1 si inconnu
 * @param step     étape de post-traitement en cours, s'il y en a une
 * @param fileName nom du fichier final, une fois terminé
 */
public record JobView(
        String id,
        String url,
        String title,
        String thumbnailUrl,
        String folder,
        FormatOptions options,
        JobStatus status,
        int part,
        double percent,
        Double speedBytesPerSecond,
        Long etaSeconds,
        String step,
        String fileName,
        String error,
        Instant createdAt) {
}

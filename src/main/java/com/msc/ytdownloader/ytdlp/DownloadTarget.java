package com.msc.ytdownloader.ytdlp;

/**
 * Ce qu'il faut télécharger.
 *
 * @param url          lien de la vidéo, ou de la playlist si {@code playlistItem} est donné
 * @param playlistItem numéro de la vidéo dans la playlist (à partir de 1), pour les sites qui ne
 *                     donnent pas de lien direct vers chaque vidéo ; {@code null} pour une vidéo seule
 * @param subfolder    sous-dossier de destination (le nom de la playlist), ou {@code null}
 * @param fileNamePrefix début du nom de fichier, par exemple "03 - " pour garder l'ordre de la playlist
 */
public record DownloadTarget(String url, Integer playlistItem, String subfolder, String fileNamePrefix) {

    public static DownloadTarget video(String url) {
        return new DownloadTarget(url, null, null, null);
    }

    public DownloadTarget {
        subfolder = safeFolderName(subfolder);
        if (fileNamePrefix != null && fileNamePrefix.isBlank()) {
            fileNamePrefix = null;
        }
    }

    /** Retire les caractères interdits dans un nom de dossier (Mac, Windows) et les « .. ». */
    static String safeFolderName(String name) {
        if (name == null) {
            return null;
        }
        String safe = name.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", " ")
                .replaceAll("\\s+", " ")
                .replaceAll("^[.\\s]+|[.\\s]+$", "");
        if (safe.length() > 100) {
            safe = safe.substring(0, 100).strip();
        }
        return safe.isEmpty() ? null : safe;
    }
}

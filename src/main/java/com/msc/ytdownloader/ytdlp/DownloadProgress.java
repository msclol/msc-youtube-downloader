package com.msc.ytdownloader.ytdlp;

/**
 * Avancement d'un téléchargement.
 *
 * @param downloadedBytes octets reçus
 * @param totalBytes      taille totale (exacte ou estimée), ou {@code null} si inconnue
 * @param speedBytesPerSecond vitesse, ou {@code null}
 * @param etaSeconds      temps restant estimé, ou {@code null}
 */
public record DownloadProgress(long downloadedBytes, Long totalBytes, Double speedBytesPerSecond, Long etaSeconds) {

    /** Pourcentage entre 0 et 100, ou -1 si la taille totale est inconnue. */
    public double percent() {
        if (totalBytes == null || totalBytes <= 0) {
            return -1;
        }
        return Math.min(100.0, downloadedBytes * 100.0 / totalBytes);
    }
}

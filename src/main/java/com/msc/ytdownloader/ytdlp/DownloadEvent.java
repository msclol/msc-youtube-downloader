package com.msc.ytdownloader.ytdlp;

/** Ce que yt-dlp signale pendant un téléchargement. */
public sealed interface DownloadEvent {

    /** Octets reçus pour le flux en cours (vidéo, puis audio). */
    record Progress(DownloadProgress progress) implements DownloadEvent {
    }

    /** Un post-traitement ffmpeg démarre : assemblage, conversion... */
    record PostProcessing(String step) implements DownloadEvent {
    }
}

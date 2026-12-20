package com.msc.ytdownloader.ytdlp;

/** Ce que l'on veut récupérer. L'étape 2 ajoutera le choix fin des formats et codecs. */
public enum MediaType {
    /** Meilleure vidéo + audio, assemblés en MP4. */
    VIDEO_MP4,
    /** Audio seul, converti en MP3. */
    AUDIO_MP3
}

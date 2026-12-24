package com.msc.ytdownloader.ytdlp;

import java.util.List;

/** Une playlist (ou une chaîne, un album...) et les vidéos qu'elle contient. */
public record PlaylistInfo(
        String id,
        String title,
        String uploader,
        String webpageUrl,
        String site,
        List<Entry> entries) {

    /**
     * Une vidéo de la playlist.
     *
     * @param index position dans la playlist, à partir de 1
     * @param url   lien direct vers la vidéo, ou {@code null} si le site n'en donne pas
     */
    public record Entry(int index, String id, String title, String url, Long durationSeconds, String thumbnailUrl) {
    }
}

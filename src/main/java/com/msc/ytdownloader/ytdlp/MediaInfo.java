package com.msc.ytdownloader.ytdlp;

/**
 * Résultat de l'analyse d'un lien : une vidéo ou une playlist.
 *
 * @param type "video" ou "playlist"
 */
public record MediaInfo(String type, VideoInfo video, PlaylistInfo playlist) {

    public static MediaInfo of(VideoInfo video) {
        return new MediaInfo("video", video, null);
    }

    public static MediaInfo of(PlaylistInfo playlist) {
        return new MediaInfo("playlist", null, playlist);
    }
}

package com.msc.ytdownloader.ytdlp;

import java.util.List;

/**
 * Informations sur une vidéo, lues avant le téléchargement.
 *
 * @param availableHeights résolutions proposées par le site, de la plus haute à la plus basse
 * @param videoCodecs      codecs vidéo proposés (H264, VP9, AV1)
 * @param hdrAvailable     une version HDR existe
 */
public record VideoInfo(
        String id,
        String title,
        String uploader,
        Long durationSeconds,
        String thumbnailUrl,
        String webpageUrl,
        String site,
        List<Integer> availableHeights,
        List<FormatOptions.VideoCodec> videoCodecs,
        boolean hdrAvailable) {
}

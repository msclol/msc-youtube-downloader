package com.msc.ytdownloader.ytdlp;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Ce que l'utilisateur veut récupérer, et sous quelle forme.
 *
 * @param mode       vidéo, audio seul ou meilleure qualité automatique
 * @param container  conteneur vidéo (mode VIDEO)
 * @param videoCodec codec vidéo préféré (mode VIDEO)
 * @param maxHeight  résolution maximale en pixels de hauteur, ou {@code null} pour la meilleure
 * @param hdr        préférer une version HDR quand elle existe (mode VIDEO)
 * @param audioFormat format audio (mode AUDIO)
 */
public record FormatOptions(
        Mode mode,
        Container container,
        VideoCodec videoCodec,
        Integer maxHeight,
        Boolean hdr,
        AudioFormat audioFormat) {

    public enum Mode { AUTO, VIDEO, AUDIO }

    public enum Container { MP4, WEBM, MKV }

    /** Codecs vidéo, avec leur nom dans le tri de formats de yt-dlp. */
    public enum VideoCodec {
        ANY(null), H264("h264"), VP9("vp9"), AV1("av01");

        final String sortName;

        VideoCodec(String sortName) {
            this.sortName = sortName;
        }
    }

    public enum AudioFormat {
        MP3, M4A, OPUS, FLAC, WAV;

        boolean lossless() {
            return this == FLAC || this == WAV;
        }
    }

    public FormatOptions {
        if (mode == null) {
            mode = Mode.AUTO;
        }
        if (container == null) {
            container = Container.MP4;
        }
        if (videoCodec == null) {
            videoCodec = VideoCodec.ANY;
        }
        if (hdr == null) {
            hdr = false;
        }
        if (audioFormat == null) {
            audioFormat = AudioFormat.MP3;
        }
        if (maxHeight != null && maxHeight <= 0) {
            maxHeight = null;
        }
        if (mode == Mode.VIDEO && container == Container.WEBM && videoCodec == VideoCodec.H264) {
            throw new IllegalArgumentException("Le WebM n'accepte pas le H.264 : choisis VP9 ou AV1, ou un autre conteneur.");
        }
    }

    public static FormatOptions auto() {
        return new FormatOptions(Mode.AUTO, null, null, null, false, null);
    }

    public static FormatOptions video(Container container, VideoCodec codec, Integer maxHeight, boolean hdr) {
        return new FormatOptions(Mode.VIDEO, container, codec, maxHeight, hdr, null);
    }

    public static FormatOptions audio(AudioFormat format) {
        return new FormatOptions(Mode.AUDIO, null, null, null, false, format);
    }

    /** Arguments yt-dlp qui sélectionnent et convertissent les formats. */
    List<String> toYtDlpArgs() {
        List<String> args = new ArrayList<>();
        switch (mode) {
            case AUTO -> args.addAll(List.of("--format", "bv*+ba/b"));
            case VIDEO -> {
                args.addAll(List.of("--format", "bv*+ba/b"));
                // Un tri plutôt qu'un filtre strict : si la combinaison exacte n'existe pas,
                // yt-dlp se rabat sur la plus proche au lieu d'échouer.
                List<String> sort = new ArrayList<>();
                if (maxHeight != null) {
                    sort.add("res:" + maxHeight);
                }
                sort.add(hdr ? "hdr:12" : "hdr:sdr");
                if (videoCodec.sortName != null) {
                    sort.add("vcodec:" + videoCodec.sortName);
                }
                switch (container) {
                    case MP4 -> sort.add("acodec:aac");
                    case WEBM -> sort.add("acodec:opus");
                    case MKV -> { }
                }
                args.addAll(List.of("--format-sort", String.join(",", sort)));
                args.addAll(List.of("--merge-output-format", lower(container)));
                if (container == Container.WEBM) {
                    // Le WebM n'accepte que VP8/VP9/AV1 : si le site ne propose que du H.264,
                    // ffmpeg réencode (plus lent). Un fichier déjà en WebM n'est pas retouché.
                    args.addAll(List.of("--recode-video", "webm"));
                } else {
                    // MP4 et MKV acceptent les codecs récents : un simple changement de conteneur suffit.
                    args.addAll(List.of("--remux-video", lower(container)));
                }
            }
            case AUDIO -> {
                args.addAll(List.of("--format", "ba/b"));
                args.addAll(List.of("--extract-audio", "--audio-format", lower(audioFormat)));
                if (!audioFormat.lossless()) {
                    args.addAll(List.of("--audio-quality", "0"));
                }
            }
        }
        return args;
    }

    /** Modèle du nom de fichier final. */
    String outputTemplate() {
        return switch (mode) {
            case AUTO -> "%(title)s [%(id)s] best.%(ext)s";
            case VIDEO -> "%(title)s [%(id)s]%(height& {}p|)s.%(ext)s";
            // Nom distinct de la vidéo : sinon yt-dlp réutiliserait une vidéo déjà
            // téléchargée pour en extraire l'audio, puis la supprimerait.
            case AUDIO -> "%(title)s [%(id)s] audio.%(ext)s";
        };
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}

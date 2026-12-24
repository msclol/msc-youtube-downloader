package com.msc.ytdownloader.ytdlp;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.msc.ytdownloader.config.DownloaderProperties;
import com.msc.ytdownloader.config.ExecutableResolver;
import com.msc.ytdownloader.ytdlp.FormatOptions.VideoCodec;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Pilote l'outil en ligne de commande yt-dlp depuis Java.
 * <p>
 * yt-dlp fait le vrai travail (extraction, téléchargement) et ffmpeg l'assemblage
 * et la conversion. Ce service construit les commandes et lit leurs sorties.
 */
@Service
public class YtDlpService {

    private static final Logger log = LoggerFactory.getLogger(YtDlpService.class);

    static final String PROGRESS_PREFIX = "MSCPROGRESS|";
    static final String POSTPROCESS_PREFIX = "MSCPOST|";
    static final String FILE_PREFIX = "MSCFILE|";

    /** Sous-dossier des fichiers en cours de téléchargement. */
    static final String WORK_DIR = ".en-cours";

    private static final String PROGRESS_TEMPLATE = "download:" + PROGRESS_PREFIX
            + "%(progress.downloaded_bytes)s|%(progress.total_bytes)s|%(progress.total_bytes_estimate)s"
            + "|%(progress.speed)s|%(progress.eta)s";
    private static final String POSTPROCESS_TEMPLATE = "postprocess:" + POSTPROCESS_PREFIX
            + "%(progress.postprocessor)s|%(progress.status)s";

    private final DownloaderProperties properties;
    private final ObjectMapper objectMapper;

    public YtDlpService(DownloaderProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /** Chemin de yt-dlp, s'il est installé. */
    public Optional<Path> ytDlpPath() {
        return ExecutableResolver.resolve(properties.ytDlp());
    }

    /** Chemin de ffmpeg, s'il est installé. */
    public Optional<Path> ffmpegPath() {
        return ExecutableResolver.resolve(properties.ffmpeg());
    }

    public Path downloadDir() {
        return properties.downloadDir();
    }

    /** Version de yt-dlp, par exemple "2026.12.12". */
    public String version() {
        List<String> lines = run(List.of(ytDlp(), "--version"), line -> { }, process -> { });
        return lines.isEmpty() ? "inconnue" : lines.getFirst().trim();
    }

    /** Lit le titre, la miniature, les résolutions disponibles... d'une vidéo seule. */
    public VideoInfo fetchInfo(String url) {
        MediaInfo info = analyze(url, true);
        return info.video();
    }

    /**
     * Analyse un lien sans rien télécharger.
     *
     * @param videoOnly pour un lien qui désigne une vidéo dans une playlist (YouTube « watch?v=…&list=… ») :
     *                  {@code true} ne lit que la vidéo, {@code false} lit toute la playlist
     */
    public MediaInfo analyze(String url, boolean videoOnly) {
        List<String> command = new ArrayList<>(List.of(ytDlp(), "--dump-single-json", "--flat-playlist",
                "--no-warnings"));
        command.add(videoOnly ? "--no-playlist" : "--yes-playlist");
        command.addAll(List.of("--", url));
        String json = run(command, line -> { }, process -> { }).stream()
                .filter(line -> line.startsWith("{"))
                .findFirst()
                .orElseThrow(() -> new YtDlpException("Réponse inattendue de yt-dlp pour " + url));
        JsonNode node = objectMapper.readTree(json);
        String type = text(node, "_type");
        if ("playlist".equals(type) || "multi_video".equals(type)) {
            return MediaInfo.of(parsePlaylist(node, url));
        }
        return MediaInfo.of(parseInfo(node, url));
    }

    PlaylistInfo parsePlaylist(JsonNode node, String url) {
        List<PlaylistInfo.Entry> entries = new ArrayList<>();
        JsonNode items = node.get("entries");
        if (items != null && items.isArray()) {
            int index = 0;
            for (JsonNode item : items) {
                index++;
                // Une entrée "url" pointe vers la page de la vidéo ; les autres (vidéos intégrées
                // dans une page) se téléchargent via la playlist et leur numéro.
                String entryUrl = "url".equals(text(item, "_type")) || item.hasNonNull("ie_key")
                        ? text(item, "url") : null;
                if (entryUrl != null && !entryUrl.matches("(?i)^https?://.*")) {
                    entryUrl = null;
                }
                entries.add(new PlaylistInfo.Entry(
                        index,
                        text(item, "id"),
                        Optional.ofNullable(text(item, "title")).orElse("Vidéo " + index),
                        entryUrl,
                        item.hasNonNull("duration") ? Math.round(item.get("duration").asDouble()) : null,
                        thumbnail(item)));
            }
        }
        return new PlaylistInfo(
                text(node, "id"),
                Optional.ofNullable(text(node, "title")).orElse("Playlist"),
                Optional.ofNullable(text(node, "uploader")).orElse(text(node, "channel")),
                Optional.ofNullable(text(node, "webpage_url")).orElse(url),
                text(node, "extractor_key"),
                entries);
    }

    /** La miniature d'une entrée : le champ "thumbnail", sinon la plus grande de "thumbnails". */
    private static String thumbnail(JsonNode item) {
        String direct = text(item, "thumbnail");
        if (direct != null) {
            return direct;
        }
        JsonNode thumbnails = item.get("thumbnails");
        if (thumbnails == null || !thumbnails.isArray() || thumbnails.isEmpty()) {
            return null;
        }
        return text(thumbnails.get(thumbnails.size() - 1), "url");
    }

    VideoInfo parseInfo(JsonNode node, String url) {
        Set<Integer> heights = new TreeSet<>(Comparator.reverseOrder());
        Set<VideoCodec> codecs = EnumSet.noneOf(VideoCodec.class);
        boolean hdr = false;
        JsonNode formats = node.get("formats");
        if (formats != null && formats.isArray()) {
            for (JsonNode format : formats) {
                String vcodec = Optional.ofNullable(text(format, "vcodec")).orElse("none");
                if (vcodec.equals("none")) {
                    continue;
                }
                if (format.hasNonNull("height")) {
                    heights.add(format.get("height").asInt());
                }
                codecFamily(vcodec).ifPresent(codecs::add);
                String range = text(format, "dynamic_range");
                hdr |= range != null && !range.equals("SDR");
            }
        }
        return new VideoInfo(
                text(node, "id"),
                text(node, "title"),
                Optional.ofNullable(text(node, "uploader")).orElse(text(node, "channel")),
                node.hasNonNull("duration") ? Math.round(node.get("duration").asDouble()) : null,
                text(node, "thumbnail"),
                Optional.ofNullable(text(node, "webpage_url")).orElse(url),
                text(node, "extractor_key"),
                List.copyOf(heights),
                List.copyOf(codecs),
                hdr);
    }

    private static Optional<VideoCodec> codecFamily(String vcodec) {
        if (vcodec.startsWith("avc") || vcodec.startsWith("h264")) {
            return Optional.of(VideoCodec.H264);
        }
        if (vcodec.startsWith("vp09") || vcodec.startsWith("vp9")) {
            return Optional.of(VideoCodec.VP9);
        }
        if (vcodec.startsWith("av01")) {
            return Optional.of(VideoCodec.AV1);
        }
        return Optional.empty();
    }

    /**
     * Télécharge une vidéo (ou son audio) dans le dossier configuré.
     *
     * @param onEvent   appelé à chaque avancement ou étape de post-traitement
     * @param onProcess reçoit le processus yt-dlp dès son lancement, pour pouvoir l'annuler
     * @return le chemin du fichier final
     */
    public Path download(DownloadTarget target, FormatOptions options, Consumer<DownloadEvent> onEvent,
            Consumer<Process> onProcess) {
        Path dir = target.subfolder() == null
                ? properties.downloadDir()
                : properties.downloadDir().resolve(target.subfolder());
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new YtDlpException("Impossible de créer le dossier " + dir, e);
        }

        // Chaque téléchargement travaille dans son propre dossier : deux téléchargements de la même
        // vidéo (MP4 puis MKV par exemple) ne réutilisent ni ne suppriment le fichier de l'autre.
        // Le fichier final est ensuite déplacé dans le dossier de téléchargement.
        Path work = properties.downloadDir().resolve(WORK_DIR).resolve(UUID.randomUUID().toString());
        List<String> files = new ArrayList<>();
        try {
            run(buildDownloadCommand(target, options, work), line -> {
                if (line.startsWith(PROGRESS_PREFIX)) {
                    parseProgress(line).map(DownloadEvent.Progress::new).ifPresent(onEvent);
                } else if (line.startsWith(POSTPROCESS_PREFIX)) {
                    parsePostProcessing(line).ifPresent(onEvent);
                } else if (line.startsWith(FILE_PREFIX)) {
                    files.add(line.substring(FILE_PREFIX.length()).trim());
                }
            }, onProcess);
            if (files.isEmpty()) {
                throw new YtDlpException("yt-dlp n'a indiqué aucun fichier final pour " + target.url());
            }
            return moveToDownloadDir(Path.of(files.getLast()), dir);
        } finally {
            deleteQuietly(work);
        }
    }

    /** Déplace le fichier, en ajoutant " (2)", " (3)"... si le nom est déjà pris. */
    static Path moveToDownloadDir(Path file, Path dir) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        Path target = dir.resolve(name);
        for (int i = 2; Files.exists(target); i++) {
            target = dir.resolve(base + " (" + i + ")" + ext);
        }
        try {
            Files.createDirectories(dir);
            return Files.move(file, target);
        } catch (IOException e) {
            throw new YtDlpException("Impossible de déplacer le fichier vers " + target, e);
        }
    }

    List<String> buildDownloadCommand(DownloadTarget target, FormatOptions options, Path work) {
        List<String> command = new ArrayList<>(List.of(ytDlp()));
        if (target.playlistItem() == null) {
            command.add("--no-playlist");
        } else {
            command.addAll(List.of("--yes-playlist", "--playlist-items", target.playlistItem().toString()));
        }
        String output = options.outputTemplate();
        if (target.fileNamePrefix() != null) {
            // "%" a un sens dans les modèles de yt-dlp : on le double
            output = target.fileNamePrefix().replace("%", "%%") + output;
        }
        command.addAll(List.of(
                "--newline",
                "--progress",
                "--progress-delta", "0.5",
                "--color", "never",
                "--progress-template", PROGRESS_TEMPLATE,
                "--progress-template", POSTPROCESS_TEMPLATE,
                "--print", "after_move:" + FILE_PREFIX + "%(filepath)s",
                "--embed-metadata",
                "--paths", work.toString(),
                "--output", output));
        ffmpegPath().ifPresent(ffmpeg -> command.addAll(List.of("--ffmpeg-location", ffmpeg.toString())));
        command.addAll(options.toYtDlpArgs());
        command.addAll(List.of("--", target.url()));
        return command;
    }

    static Optional<DownloadProgress> parseProgress(String line) {
        String[] parts = line.substring(PROGRESS_PREFIX.length()).trim().split("\\|", -1);
        if (parts.length < 5) {
            return Optional.empty();
        }
        Double downloaded = number(parts[0]);
        if (downloaded == null) {
            return Optional.empty();
        }
        Double total = Optional.ofNullable(number(parts[1])).orElse(number(parts[2]));
        Double eta = number(parts[4]);
        return Optional.of(new DownloadProgress(
                downloaded.longValue(),
                total == null ? null : total.longValue(),
                number(parts[3]),
                eta == null ? null : eta.longValue()));
    }

    static Optional<DownloadEvent> parsePostProcessing(String line) {
        String[] parts = line.substring(POSTPROCESS_PREFIX.length()).trim().split("\\|", -1);
        if (parts.length < 2 || !parts[1].equals("started")) {
            return Optional.empty();
        }
        String step = switch (parts[0]) {
            case "Merger" -> "Assemblage de la vidéo et du son";
            case "ExtractAudio" -> "Conversion de l'audio";
            case "VideoRemuxer" -> "Mise au format du conteneur";
            case "VideoConvertor" -> "Réencodage de la vidéo (peut être long)";
            case "FFmpegMetadata", "Metadata" -> "Ajout des métadonnées";
            case "MoveFiles" -> "Finalisation";
            default -> "Traitement (" + parts[0] + ")";
        };
        return Optional.of(new DownloadEvent.PostProcessing(step));
    }

    private static void deleteQuietly(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (var paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException e) {
            log.warn("Impossible de nettoyer {}", dir, e);
        }
    }

    private static Double number(String value) {
        try {
            return Double.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null; // yt-dlp écrit "NA" quand la valeur est inconnue
        }
    }

    private String ytDlp() {
        return ytDlpPath()
                .map(Path::toString)
                .orElseThrow(() -> new YtDlpException(
                        "yt-dlp est introuvable. Installe-le avec : brew install yt-dlp"));
    }

    private List<String> run(List<String> command, Consumer<String> onLine, Consumer<Process> onProcess) {
        log.debug("Lancement : {}", command);
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        // yt-dlp est écrit en Python : on force une sortie UTF-8 (titres avec accents, emojis...)
        builder.environment().put("PYTHONIOENCODING", "utf-8");
        try {
            Process process = builder.start();
            onProcess.accept(process);
            process.getOutputStream().close();
            List<String> output = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.add(line);
                    onLine.accept(line);
                }
            }
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new YtDlpException("yt-dlp ne s'est pas arrêté");
            }
            if (process.exitValue() != 0) {
                String error = output.stream()
                        .filter(l -> l.startsWith("ERROR:"))
                        .reduce((first, second) -> second)
                        .orElse("yt-dlp a échoué (code " + process.exitValue() + ")");
                throw new YtDlpException(error);
            }
            return output;
        } catch (IOException e) {
            throw new YtDlpException("Impossible de lancer yt-dlp", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new YtDlpException("Téléchargement interrompu", e);
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }
}

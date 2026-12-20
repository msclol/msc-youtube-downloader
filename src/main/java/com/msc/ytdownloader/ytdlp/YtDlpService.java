package com.msc.ytdownloader.ytdlp;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.msc.ytdownloader.config.DownloaderProperties;
import com.msc.ytdownloader.config.ExecutableResolver;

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
    static final String FILE_PREFIX = "MSCFILE|";

    private static final String PROGRESS_TEMPLATE = "download:" + PROGRESS_PREFIX
            + "%(progress.downloaded_bytes)s|%(progress.total_bytes)s|%(progress.total_bytes_estimate)s"
            + "|%(progress.speed)s|%(progress.eta)s";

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

    /** Version de yt-dlp, par exemple "2026.12.12". */
    public String version() {
        List<String> lines = run(List.of(ytDlp(), "--version"), line -> { }).output();
        return lines.isEmpty() ? "inconnue" : lines.getFirst().trim();
    }

    /** Lit le titre, la miniature, la durée... sans rien télécharger. */
    public VideoInfo fetchInfo(String url) {
        List<String> command = List.of(ytDlp(), "--dump-single-json", "--no-playlist", "--no-warnings", "--", url);
        RunResult result = run(command, line -> { });
        String json = result.output().stream()
                .filter(line -> line.startsWith("{"))
                .findFirst()
                .orElseThrow(() -> new YtDlpException("Réponse inattendue de yt-dlp pour " + url));
        JsonNode node = objectMapper.readTree(json);
        return new VideoInfo(
                text(node, "id"),
                text(node, "title"),
                Optional.ofNullable(text(node, "uploader")).orElse(text(node, "channel")),
                node.hasNonNull("duration") ? Math.round(node.get("duration").asDouble()) : null,
                text(node, "thumbnail"),
                Optional.ofNullable(text(node, "webpage_url")).orElse(url),
                text(node, "extractor_key"));
    }

    /**
     * Télécharge une vidéo (ou son audio) dans le dossier configuré.
     *
     * @param onProgress appelé à chaque mise à jour de l'avancement
     * @return le chemin du fichier final
     */
    public Path download(String url, MediaType type, Consumer<DownloadProgress> onProgress) {
        Path dir = properties.downloadDir();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new YtDlpException("Impossible de créer le dossier " + dir, e);
        }

        List<String> command = buildDownloadCommand(url, type, dir);
        List<String> files = new ArrayList<>();
        run(command, line -> {
            if (line.startsWith(PROGRESS_PREFIX)) {
                parseProgress(line).ifPresent(onProgress);
            } else if (line.startsWith(FILE_PREFIX)) {
                files.add(line.substring(FILE_PREFIX.length()).trim());
            }
        });
        if (files.isEmpty()) {
            throw new YtDlpException("yt-dlp n'a indiqué aucun fichier final pour " + url);
        }
        return Path.of(files.getLast());
    }

    List<String> buildDownloadCommand(String url, MediaType type, Path dir) {
        List<String> command = new ArrayList<>(List.of(
                ytDlp(),
                "--no-playlist",
                "--newline",
                "--progress",
                "--color", "never",
                "--progress-template", PROGRESS_TEMPLATE,
                "--print", "after_move:" + FILE_PREFIX + "%(filepath)s",
                "--paths", dir.toString(),
                "--output", outputTemplate(type)));
        ffmpegPath().ifPresent(ffmpeg -> command.addAll(List.of("--ffmpeg-location", ffmpeg.toString())));

        switch (type) {
            case VIDEO_MP4 -> command.addAll(List.of(
                    "--format", "bv*+ba/b",
                    "--merge-output-format", "mp4"));
            case AUDIO_MP3 -> command.addAll(List.of(
                    "--format", "ba/b",
                    "--extract-audio",
                    "--audio-format", "mp3",
                    "--audio-quality", "0"));
        }
        command.addAll(List.of("--", url));
        return command;
    }

    /**
     * Nom du fichier final. L'audio a son propre suffixe : sinon yt-dlp réutiliserait
     * la vidéo déjà téléchargée pour en extraire le MP3, puis la supprimerait.
     */
    private static String outputTemplate(MediaType type) {
        return switch (type) {
            case VIDEO_MP4 -> "%(title)s [%(id)s].%(ext)s";
            case AUDIO_MP3 -> "%(title)s [%(id)s] (audio).%(ext)s";
        };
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

    private RunResult run(List<String> command, Consumer<String> onLine) {
        log.debug("Lancement : {}", command);
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        // yt-dlp est écrit en Python : on force une sortie UTF-8 (titres avec accents, emojis...)
        builder.environment().put("PYTHONIOENCODING", "utf-8");
        try {
            Process process = builder.start();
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
            return new RunResult(output);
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

    private record RunResult(List<String> output) {
    }
}

package com.msc.ytdownloader.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.msc.ytdownloader.job.DownloadJobService;
import com.msc.ytdownloader.job.JobView;
import com.msc.ytdownloader.ytdlp.DownloadTarget;
import com.msc.ytdownloader.ytdlp.FormatOptions;
import com.msc.ytdownloader.ytdlp.MediaInfo;
import com.msc.ytdownloader.ytdlp.YtDlpException;
import com.msc.ytdownloader.ytdlp.YtDlpService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** API utilisée par la page web. */
@RestController
@RequestMapping("/api")
public class ApiController {

    private final YtDlpService ytDlp;
    private final DownloadJobService jobs;

    public ApiController(YtDlpService ytDlp, DownloadJobService jobs) {
        this.ytDlp = ytDlp;
        this.jobs = jobs;
    }

    /** Indique si yt-dlp et ffmpeg sont bien trouvés. */
    @GetMapping("/status")
    public Map<String, Object> status() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("ytDlp", ytDlp.ytDlpPath().map(Path::toString).orElse(null));
        status.put("ytDlpVersion", ytDlp.ytDlpPath().isPresent() ? ytDlp.version() : null);
        status.put("ffmpeg", ytDlp.ffmpegPath().map(Path::toString).orElse(null));
        status.put("downloadDir", ytDlp.downloadDir().toString());
        return status;
    }

    /** Analyse un lien : vidéo seule ou playlist. */
    @PostMapping("/info")
    public MediaInfo info(@Valid @RequestBody InfoRequest request) {
        return ytDlp.analyze(request.url().trim(), request.videoOnly());
    }

    @GetMapping("/jobs")
    public List<JobView> jobs() {
        return jobs.list();
    }

    @PostMapping("/jobs")
    public ResponseEntity<JobView> download(@Valid @RequestBody DownloadRequest request) {
        DownloadTarget target = new DownloadTarget(request.url().trim(), request.playlistItem(), null, null);
        JobView job = jobs.submit(target, request.title(), request.thumbnailUrl(), request.options());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(job);
    }

    /**
     * Télécharge une sélection de vidéos d'une playlist, une par une (deux à la fois),
     * dans un sous-dossier au nom de la playlist si demandé.
     */
    @PostMapping("/jobs/playlist")
    public ResponseEntity<List<JobView>> downloadPlaylist(@Valid @RequestBody PlaylistRequest request) {
        String folder = request.useFolder() ? request.title() : null;
        int digits = Math.max(2, String.valueOf(request.items().stream()
                .mapToInt(PlaylistItem::index).max().orElse(1)).length());
        List<JobView> created = request.items().stream()
                .map(item -> {
                    // Lien direct quand le site en donne un, sinon la playlist et le numéro de la vidéo
                    DownloadTarget target = item.url() != null && !item.url().isBlank()
                            ? new DownloadTarget(item.url().trim(), null, folder, prefix(item, digits, folder))
                            : new DownloadTarget(request.url().trim(), item.index(), folder, prefix(item, digits, folder));
                    return jobs.submit(target, item.title(), item.thumbnailUrl(), request.options());
                })
                .toList();
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(created);
    }

    /** Dans un dossier de playlist, les fichiers commencent par leur numéro pour garder l'ordre. */
    private static String prefix(PlaylistItem item, int digits, String folder) {
        return folder == null ? null : String.format("%0" + digits + "d - ", item.index());
    }

    @DeleteMapping("/jobs/{id}")
    public ResponseEntity<Void> cancel(@PathVariable String id) {
        return jobs.cancel(id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @DeleteMapping("/jobs")
    public ResponseEntity<Void> clearFinished() {
        jobs.clearFinished();
        return ResponseEntity.noContent().build();
    }

    /** Envoie le fichier terminé au navigateur. */
    @GetMapping("/jobs/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable String id) {
        return jobs.file(id)
                .filter(Files::isRegularFile)
                .map(file -> ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                                .filename(file.getFileName().toString(), java.nio.charset.StandardCharsets.UTF_8)
                                .build().toString())
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .<Resource>body(new FileSystemResource(file)))
                .orElse(ResponseEntity.notFound().build());
    }

    /** Flux en direct de l'avancement des téléchargements. */
    @GetMapping(path = "/jobs/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return jobs.subscribe();
    }

    @ExceptionHandler(YtDlpException.class)
    public ResponseEntity<Map<String, String>> onYtDlpError(YtDlpException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> onBadRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    /** @param videoOnly pour un lien « vidéo dans une playlist », ne lire que la vidéo */
    public record InfoRequest(@NotBlank String url, boolean videoOnly) {
    }

    public record DownloadRequest(@NotBlank String url, @Min(1) Integer playlistItem, String title,
            String thumbnailUrl, @NotNull FormatOptions options) {
    }

    public record PlaylistRequest(@NotBlank String url, String title, boolean useFolder,
            @NotEmpty @Size(max = 5000) List<@Valid PlaylistItem> items, @NotNull FormatOptions options) {
    }

    public record PlaylistItem(@Min(1) int index, String url, String title, String thumbnailUrl) {
    }
}

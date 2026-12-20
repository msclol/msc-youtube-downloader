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
import com.msc.ytdownloader.ytdlp.FormatOptions;
import com.msc.ytdownloader.ytdlp.VideoInfo;
import com.msc.ytdownloader.ytdlp.YtDlpException;
import com.msc.ytdownloader.ytdlp.YtDlpService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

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

    @PostMapping("/info")
    public VideoInfo info(@Valid @RequestBody InfoRequest request) {
        return ytDlp.fetchInfo(request.url().trim());
    }

    @GetMapping("/jobs")
    public List<JobView> jobs() {
        return jobs.list();
    }

    @PostMapping("/jobs")
    public ResponseEntity<JobView> download(@Valid @RequestBody DownloadRequest request) {
        JobView job = jobs.submit(request.url().trim(), request.title(), request.thumbnailUrl(), request.options());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(job);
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

    public record InfoRequest(@NotBlank String url) {
    }

    public record DownloadRequest(@NotBlank String url, String title, String thumbnailUrl,
            @NotNull FormatOptions options) {
    }
}

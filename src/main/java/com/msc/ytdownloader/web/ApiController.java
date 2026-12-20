package com.msc.ytdownloader.web;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.msc.ytdownloader.ytdlp.MediaType;
import com.msc.ytdownloader.ytdlp.VideoInfo;
import com.msc.ytdownloader.ytdlp.YtDlpException;
import com.msc.ytdownloader.ytdlp.YtDlpService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * API de l'étape 1, pour vérifier que tout fonctionne.
 * La page web de l'étape 2 s'appuiera dessus.
 */
@RestController
@RequestMapping("/api")
public class ApiController {

    private final YtDlpService ytDlp;

    public ApiController(YtDlpService ytDlp) {
        this.ytDlp = ytDlp;
    }

    /** Indique si yt-dlp et ffmpeg sont bien trouvés. */
    @GetMapping("/status")
    public Map<String, Object> status() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("ytDlp", ytDlp.ytDlpPath().map(Path::toString).orElse(null));
        status.put("ytDlpVersion", ytDlp.ytDlpPath().isPresent() ? ytDlp.version() : null);
        status.put("ffmpeg", ytDlp.ffmpegPath().map(Path::toString).orElse(null));
        return status;
    }

    @PostMapping("/info")
    public VideoInfo info(@Valid @RequestBody InfoRequest request) {
        return ytDlp.fetchInfo(request.url());
    }

    /** Téléchargement simple et bloquant. L'étape 2 le rendra asynchrone avec une barre de progression. */
    @PostMapping("/download")
    public Map<String, String> download(@Valid @RequestBody DownloadRequest request) {
        Path file = ytDlp.download(request.url(), request.type(), progress -> { });
        return Map.of("file", file.toString());
    }

    @ExceptionHandler(YtDlpException.class)
    public ResponseEntity<Map<String, String>> onError(YtDlpException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", e.getMessage()));
    }

    public record InfoRequest(@NotBlank String url) {
    }

    public record DownloadRequest(@NotBlank String url, @NotNull MediaType type) {
    }
}

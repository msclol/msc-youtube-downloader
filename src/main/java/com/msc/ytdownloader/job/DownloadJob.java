package com.msc.ytdownloader.job;

import java.nio.file.Path;
import java.time.Instant;

import com.msc.ytdownloader.ytdlp.DownloadProgress;
import com.msc.ytdownloader.ytdlp.DownloadTarget;
import com.msc.ytdownloader.ytdlp.FormatOptions;

/** Un téléchargement et son état. Toutes les méthodes sont synchronisées : plusieurs threads y touchent. */
class DownloadJob {

    private final String id;
    private final DownloadTarget target;
    private final String title;
    private final String thumbnailUrl;
    private final FormatOptions options;
    private final Instant createdAt = Instant.now();

    private JobStatus status = JobStatus.QUEUED;
    private int part = 1;
    private long lastDownloaded;
    private DownloadProgress progress;
    private String step;
    private Path file;
    private String error;
    private Process process;

    DownloadJob(String id, DownloadTarget target, String title, String thumbnailUrl, FormatOptions options) {
        this.id = id;
        this.target = target;
        this.title = title;
        this.thumbnailUrl = thumbnailUrl;
        this.options = options;
    }

    String id() {
        return id;
    }

    DownloadTarget target() {
        return target;
    }

    String title() {
        return title;
    }

    String thumbnailUrl() {
        return thumbnailUrl;
    }

    Instant createdAt() {
        return createdAt;
    }

    synchronized String error() {
        return error;
    }

    FormatOptions options() {
        return options;
    }

    synchronized Path file() {
        return file;
    }

    synchronized JobStatus status() {
        return status;
    }

    /** @return false si le téléchargement a été annulé avant de démarrer */
    synchronized boolean start(Process process) {
        this.process = process;
        if (status == JobStatus.CANCELLED) {
            process.destroy();
            return false;
        }
        status = JobStatus.DOWNLOADING;
        return true;
    }

    synchronized void progress(DownloadProgress update) {
        if (status.finished()) {
            return;
        }
        // Le compteur repart de zéro quand yt-dlp passe au flux suivant (le son après l'image).
        if (update.downloadedBytes() < lastDownloaded / 2) {
            part++;
        }
        lastDownloaded = update.downloadedBytes();
        progress = update;
        status = JobStatus.DOWNLOADING;
        step = null;
    }

    synchronized void postProcessing(String step) {
        if (status.finished()) {
            return;
        }
        status = JobStatus.PROCESSING;
        this.step = step;
    }

    synchronized void done(Path file) {
        this.file = file;
        status = JobStatus.DONE;
        step = null;
        process = null;
    }

    synchronized void failed(String error) {
        if (status == JobStatus.CANCELLED) {
            return;
        }
        this.error = error;
        status = JobStatus.FAILED;
        step = null;
        process = null;
    }

    /** @return false si le téléchargement était déjà fini */
    synchronized boolean cancel() {
        if (status.finished()) {
            return false;
        }
        status = JobStatus.CANCELLED;
        step = null;
        if (process != null) {
            process.descendants().forEach(ProcessHandle::destroy); // ffmpeg lancé par yt-dlp
            process.destroy();
        }
        return true;
    }

    synchronized JobView view() {
        return new JobView(id, target.url(), title, thumbnailUrl, target.subfolder(), options, status, part,
                status == JobStatus.DONE ? 100 : progress == null ? -1 : progress.percent(),
                progress == null ? null : progress.speedBytesPerSecond(),
                progress == null ? null : progress.etaSeconds(),
                step,
                file == null ? null : file.getFileName().toString(),
                error,
                createdAt);
    }
}

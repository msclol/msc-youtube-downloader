package com.msc.ytdownloader.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.msc.ytdownloader.config.DownloaderProperties;
import com.msc.ytdownloader.ytdlp.DownloadTarget;
import com.msc.ytdownloader.ytdlp.FormatOptions;
import com.msc.ytdownloader.ytdlp.YtDlpService;

import tools.jackson.databind.json.JsonMapper;

class DownloadJobServiceTest {

    @TempDir
    Path downloadDir;

    private DownloadJobService jobs;
    private final List<Object> events = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        Path fake = Path.of(getClass().getResource("/fake-tools/yt-dlp").toURI());
        fake.toFile().setExecutable(true);
        jobs = new DownloadJobService(new YtDlpService(
                new DownloaderProperties(fake.toString(), "/nonexistent/ffmpeg", downloadDir),
                JsonMapper.builder().build()), events::add);
    }

    @AfterEach
    void tearDown() {
        jobs.destroy();
    }

    @Test
    void completesDownloadAndTracksParts() {
        JobView job = jobs.submit(DownloadTarget.video("https://example.com/abc"), "Ma vidéo", null, FormatOptions.auto());

        JobView done = awaitStatus(job.id(), JobStatus.DONE);
        assertThat(done.fileName()).isEqualTo("Ma vidéo [abc].mp4");
        assertThat(done.part()).isEqualTo(2);
        assertThat(done.percent()).isEqualTo(100);
        await().until(() -> !events.isEmpty());
        assertThat(events).singleElement().isInstanceOfSatisfying(JobFinishedEvent.class, event -> {
            assertThat(event.status()).isEqualTo(JobStatus.DONE);
            assertThat(event.file()).hasFileName("Ma vidéo [abc].mp4");
        });
    }

    @Test
    void reportsFailures() {
        JobView job = jobs.submit(DownloadTarget.video("https://example.com/broken"), null, null, FormatOptions.auto());

        assertThat(awaitStatus(job.id(), JobStatus.FAILED).error()).contains("Unable to download webpage");
    }

    @Test
    void cancelsRunningDownload() {
        JobView job = jobs.submit(DownloadTarget.video("https://example.com/slow"), null, null, FormatOptions.auto());
        awaitStatus(job.id(), JobStatus.DOWNLOADING);

        assertThat(jobs.cancel(job.id())).isTrue();

        assertThat(awaitStatus(job.id(), JobStatus.CANCELLED).error()).isNull();
        assertThat(jobs.cancel(job.id())).isFalse();
        assertThat(events).isEmpty(); // un téléchargement annulé ne va pas dans l'historique
    }

    @Test
    void clearsFinishedDownloads() {
        JobView job = jobs.submit(DownloadTarget.video("https://example.com/abc"), null, null, FormatOptions.auto());
        awaitStatus(job.id(), JobStatus.DONE);

        jobs.clearFinished();

        assertThat(jobs.list()).isEmpty();
    }

    private JobView awaitStatus(String id, JobStatus status) {
        return await().atMost(Duration.ofSeconds(10)).until(
                () -> jobs.list().stream().filter(j -> j.id().equals(id)).findFirst().orElseThrow(),
                view -> view.status() == status);
    }
}

package com.msc.ytdownloader.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import com.msc.ytdownloader.job.JobFinishedEvent;
import com.msc.ytdownloader.job.JobStatus;
import com.msc.ytdownloader.ytdlp.DownloadTarget;
import com.msc.ytdownloader.ytdlp.FormatOptions;
import com.msc.ytdownloader.ytdlp.FormatOptions.Container;
import com.msc.ytdownloader.ytdlp.FormatOptions.VideoCodec;

import tools.jackson.databind.json.JsonMapper;

@DataJpaTest
class HistoryServiceTest {

    @Autowired
    HistoryRepository repository;

    @TempDir
    Path dir;

    private HistoryService history;

    @BeforeEach
    void setUp() {
        history = new HistoryService(repository, JsonMapper.builder().build());
    }

    @Test
    void recordsFinishedDownloadsNewestFirst() throws Exception {
        Path file = Files.writeString(dir.resolve("clip.mp4"), "12345");
        FormatOptions options = FormatOptions.video(Container.WEBM, VideoCodec.AV1, 2160, true);

        history.onJobFinished(event("https://a", "Premier", JobStatus.DONE, file, null, options));
        history.onJobFinished(event("https://b", "Second", JobStatus.FAILED, null, "ERROR: Private video",
                FormatOptions.auto()));

        HistoryPage page = history.list(null, 0, 30);
        assertThat(page.hasMore()).isFalse();
        assertThat(page.items()).extracting(HistoryView::title).containsExactly("Second", "Premier");
        HistoryView first = page.items().get(1);
        assertThat(first.options()).isEqualTo(options);
        assertThat(first.fileName()).isEqualTo("clip.mp4");
        assertThat(first.fileSize()).isEqualTo(5L);
        assertThat(first.fileExists()).isTrue();
        assertThat(page.items().get(0).error()).contains("Private video");
        assertThat(history.file(first.id())).contains(file);
    }

    @Test
    void noticesWhenTheFileWasDeleted() throws Exception {
        Path file = Files.writeString(dir.resolve("clip.mp3"), "x");
        history.onJobFinished(event("https://a", "Audio", JobStatus.DONE, file, null, FormatOptions.auto()));
        Files.delete(file);

        HistoryView view = history.list(null, 0, 30).items().getFirst();
        assertThat(view.fileExists()).isFalse();
        assertThat(history.file(view.id())).isEmpty();
    }

    @Test
    void searchesByTitleUrlOrFolderAndPages() {
        for (int i = 1; i <= 5; i++) {
            history.onJobFinished(event("https://site/" + i, "Concert " + i, JobStatus.DONE, null, null,
                    FormatOptions.auto()));
        }
        history.onJobFinished(event("https://other", "Podcast", JobStatus.DONE, null, null, FormatOptions.auto()));

        assertThat(history.list("CONCERT", 0, 30).items()).hasSize(5);
        assertThat(history.list("other", 0, 30).items()).extracting(HistoryView::title).containsExactly("Podcast");
        HistoryPage firstPage = history.list(null, 0, 4);
        assertThat(firstPage.items()).hasSize(4);
        assertThat(firstPage.hasMore()).isTrue();
        assertThat(history.list(null, 1, 4).items()).hasSize(2);
    }

    @Test
    void deletesAndClears() {
        history.onJobFinished(event("https://a", "A", JobStatus.DONE, null, null, FormatOptions.auto()));
        history.onJobFinished(event("https://b", "B", JobStatus.DONE, null, null, FormatOptions.auto()));
        long id = history.list(null, 0, 30).items().getFirst().id();

        assertThat(history.delete(id)).isTrue();
        assertThat(history.delete(id)).isFalse();
        assertThat(history.list(null, 0, 30).items()).hasSize(1);

        history.clear();
        assertThat(history.list(null, 0, 30).items()).isEmpty();
    }

    private static JobFinishedEvent event(String url, String title, JobStatus status, Path file, String error,
            FormatOptions options) {
        return new JobFinishedEvent(new DownloadTarget(url, null, null, null), title, null, options, status, file,
                error, Instant.now());
    }
}

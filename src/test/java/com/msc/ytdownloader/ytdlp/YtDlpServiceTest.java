package com.msc.ytdownloader.ytdlp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.msc.ytdownloader.config.DownloaderProperties;

import tools.jackson.databind.json.JsonMapper;

class YtDlpServiceTest {

    @TempDir
    Path downloadDir;

    private YtDlpService service;

    @BeforeEach
    void setUp() throws Exception {
        Path fake = Path.of(getClass().getResource("/fake-tools/yt-dlp").toURI());
        fake.toFile().setExecutable(true);
        service = new YtDlpService(
                new DownloaderProperties(fake.toString(), "/nonexistent/ffmpeg", downloadDir),
                JsonMapper.builder().build());
    }

    @Test
    void readsVersion() {
        assertThat(service.version()).isEqualTo("2099.01.01");
    }

    @Test
    void readsVideoInfo() {
        VideoInfo info = service.fetchInfo("https://example.com/abc");

        assertThat(info.title()).isEqualTo("Ma vidéo");
        assertThat(info.uploader()).isEqualTo("Chaîne");
        assertThat(info.durationSeconds()).isEqualTo(62L);
        assertThat(info.site()).isEqualTo("Youtube");
    }

    @Test
    void reportsYtDlpErrors() {
        assertThatThrownBy(() -> service.fetchInfo("https://example.com/private"))
                .isInstanceOf(YtDlpException.class)
                .hasMessageContaining("Private video");
    }

    @Test
    void downloadsAndReportsProgress() {
        List<DownloadProgress> updates = new ArrayList<>();

        Path file = service.download("https://example.com/abc", MediaType.VIDEO_MP4, updates::add);

        assertThat(file).isEqualTo(Path.of("/tmp/Ma vidéo [abc].mp4"));
        assertThat(updates).extracting(DownloadProgress::percent).containsExactly(50.0, 100.0);
        assertThat(updates.getFirst().etaSeconds()).isEqualTo(5L);
    }

    @Test
    void buildsAudioCommand() {
        List<String> command = service.buildDownloadCommand("https://x", MediaType.AUDIO_MP3, downloadDir);

        assertThat(command).contains("--extract-audio", "mp3").endsWith("--", "https://x");
    }

    @Test
    void ignoresUnknownProgressValues() {
        assertThat(YtDlpService.parseProgress("MSCPROGRESS|NA|NA|NA|NA|NA")).isEmpty();
    }
}

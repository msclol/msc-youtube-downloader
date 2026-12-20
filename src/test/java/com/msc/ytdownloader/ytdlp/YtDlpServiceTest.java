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
import com.msc.ytdownloader.ytdlp.FormatOptions.AudioFormat;
import com.msc.ytdownloader.ytdlp.FormatOptions.VideoCodec;

import tools.jackson.databind.json.JsonMapper;

class YtDlpServiceTest {

    @TempDir
    Path downloadDir;

    private YtDlpService service;

    @BeforeEach
    void setUp() throws Exception {
        service = fakeService(downloadDir);
    }

    static YtDlpService fakeService(Path downloadDir) throws Exception {
        Path fake = Path.of(YtDlpServiceTest.class.getResource("/fake-tools/yt-dlp").toURI());
        fake.toFile().setExecutable(true);
        return new YtDlpService(
                new DownloaderProperties(fake.toString(), "/nonexistent/ffmpeg", downloadDir),
                JsonMapper.builder().build());
    }

    @Test
    void readsVersion() {
        assertThat(service.version()).isEqualTo("2099.01.01");
    }

    @Test
    void readsVideoInfoAndAvailableFormats() {
        VideoInfo info = service.fetchInfo("https://example.com/abc");

        assertThat(info.title()).isEqualTo("Ma vidéo");
        assertThat(info.uploader()).isEqualTo("Chaîne");
        assertThat(info.durationSeconds()).isEqualTo(62L);
        assertThat(info.site()).isEqualTo("Youtube");
        assertThat(info.availableHeights()).containsExactly(2160, 1080, 720);
        assertThat(info.videoCodecs()).containsExactly(VideoCodec.H264, VideoCodec.VP9, VideoCodec.AV1);
        assertThat(info.hdrAvailable()).isTrue();
    }

    @Test
    void reportsYtDlpErrors() {
        assertThatThrownBy(() -> service.fetchInfo("https://example.com/private"))
                .isInstanceOf(YtDlpException.class)
                .hasMessageContaining("Private video");
    }

    @Test
    void downloadsAndReportsProgressAndPostProcessing() {
        List<DownloadEvent> events = new ArrayList<>();

        Path file = service.download("https://example.com/abc", FormatOptions.auto(), events::add, p -> { });

        assertThat(file).isEqualTo(downloadDir.resolve("Ma vidéo [abc].mp4")).exists();
        assertThat(events).filteredOn(DownloadEvent.Progress.class::isInstance)
                .extracting(e -> ((DownloadEvent.Progress) e).progress().percent())
                .containsExactly(50.0, 100.0, 50.0);
        assertThat(events.getLast()).isEqualTo(new DownloadEvent.PostProcessing("Assemblage de la vidéo et du son"));
        assertThat(downloadDir.resolve(YtDlpService.WORK_DIR).toFile().list()).isNullOrEmpty();
    }

    @Test
    void neverOverwritesAnExistingFile() {
        Path first = service.download("https://example.com/abc", FormatOptions.auto(), e -> { }, p -> { });
        Path second = service.download("https://example.com/abc", FormatOptions.auto(), e -> { }, p -> { });

        assertThat(first).hasFileName("Ma vidéo [abc].mp4").exists();
        assertThat(second).hasFileName("Ma vidéo [abc] (2).mp4").exists();
    }

    @Test
    void buildsAudioCommand() {
        List<String> command = service.buildDownloadCommand("https://x", FormatOptions.audio(AudioFormat.OPUS),
                downloadDir.resolve("work"));

        assertThat(command).contains("--extract-audio", "opus").endsWith("--", "https://x");
        assertThat(command).containsSequence("--paths", downloadDir.resolve("work").toString());
    }

    @Test
    void ignoresUnknownProgressValues() {
        assertThat(YtDlpService.parseProgress("MSCPROGRESS|NA|NA|NA|NA|NA")).isEmpty();
    }

    @Test
    void ignoresFinishedPostProcessing() {
        assertThat(YtDlpService.parsePostProcessing("MSCPOST|Merger|finished")).isEmpty();
    }
}

package com.msc.ytdownloader.ytdlp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.msc.ytdownloader.ytdlp.FormatOptions.AudioFormat;
import com.msc.ytdownloader.ytdlp.FormatOptions.Container;
import com.msc.ytdownloader.ytdlp.FormatOptions.Mode;
import com.msc.ytdownloader.ytdlp.FormatOptions.VideoCodec;

class FormatOptionsTest {

    @Test
    void autoTakesBestVideoAndAudio() {
        assertThat(FormatOptions.auto().toYtDlpArgs()).containsExactly("--format", "bv*+ba/b");
    }

    @Test
    void mp4H264Full() {
        var args = FormatOptions.video(Container.MP4, VideoCodec.H264, 1080, false).toYtDlpArgs();

        assertThat(args).containsSequence("--format-sort", "res:1080,hdr:sdr,vcodec:h264,acodec:aac");
        assertThat(args).containsSequence("--merge-output-format", "mp4");
        assertThat(args).containsSequence("--remux-video", "mp4");
    }

    @Test
    void webmAv1Hdr4k() {
        var args = FormatOptions.video(Container.WEBM, VideoCodec.AV1, 2160, true).toYtDlpArgs();

        assertThat(args).containsSequence("--format-sort", "res:2160,hdr:12,vcodec:av01,acodec:opus");
        assertThat(args).containsSequence("--merge-output-format", "webm");
        assertThat(args).containsSequence("--recode-video", "webm");
    }

    @Test
    void bestResolutionWhenNoMaximum() {
        var args = FormatOptions.video(Container.MKV, VideoCodec.ANY, null, false).toYtDlpArgs();

        assertThat(args).containsSequence("--format-sort", "hdr:sdr");
    }

    @Test
    void lossyAudioUsesBestQuality() {
        assertThat(FormatOptions.audio(AudioFormat.MP3).toYtDlpArgs())
                .containsSequence("--audio-format", "mp3", "--audio-quality", "0");
    }

    @Test
    void losslessAudioHasNoQualitySetting() {
        assertThat(FormatOptions.audio(AudioFormat.FLAC).toYtDlpArgs())
                .contains("flac")
                .doesNotContain("--audio-quality");
    }

    @Test
    void rejectsH264InWebm() {
        assertThatThrownBy(() -> FormatOptions.video(Container.WEBM, VideoCodec.H264, null, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fillsDefaults() {
        var options = new FormatOptions(null, null, null, 0, false, null);

        assertThat(options.mode()).isEqualTo(Mode.AUTO);
        assertThat(options.maxHeight()).isNull();
    }

    @Test
    void audioFileNameDiffersFromVideo() {
        assertThat(FormatOptions.audio(AudioFormat.MP3).outputTemplate())
                .isNotEqualTo(FormatOptions.video(Container.MP4, VideoCodec.ANY, null, false).outputTemplate());
    }
}

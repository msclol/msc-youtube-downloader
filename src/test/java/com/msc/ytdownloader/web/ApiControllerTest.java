package com.msc.ytdownloader.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.msc.ytdownloader.job.DownloadJobService;
import com.msc.ytdownloader.ytdlp.FormatOptions;
import com.msc.ytdownloader.ytdlp.YtDlpException;
import com.msc.ytdownloader.ytdlp.YtDlpService;

@WebMvcTest(ApiController.class)
class ApiControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    YtDlpService ytDlp;

    @MockitoBean
    DownloadJobService jobs;

    @Test
    void acceptsMinimalOptionsFromThePage() throws Exception {
        mvc.perform(post("/api/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\" https://x \",\"options\":{\"mode\":\"AUDIO\",\"audioFormat\":\"OPUS\"}}"))
                .andExpect(status().isAccepted());

        verify(jobs).submit(eq("https://x"), isNull(), isNull(),
                eq(FormatOptions.audio(FormatOptions.AudioFormat.OPUS)));
    }

    @Test
    void rejectsMissingUrl() throws Exception {
        mvc.perform(post("/api/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"options\":{\"mode\":\"AUTO\"}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsYtDlpErrorMessage() throws Exception {
        when(ytDlp.fetchInfo(any())).thenThrow(new YtDlpException("ERROR: Private video"));

        mvc.perform(post("/api/info").contentType(MediaType.APPLICATION_JSON).content("{\"url\":\"https://x\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("ERROR: Private video"));
    }
}

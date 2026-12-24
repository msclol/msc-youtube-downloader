package com.msc.ytdownloader;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:context-test")
class MscYoutubeDownloaderApplicationTests {

    @Test
    void contextLoads() {
    }
}

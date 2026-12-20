package com.msc.ytdownloader.ytdlp;

/** Erreur renvoyée par yt-dlp ou survenue en le lançant. */
public class YtDlpException extends RuntimeException {

    public YtDlpException(String message) {
        super(message);
    }

    public YtDlpException(String message, Throwable cause) {
        super(message, cause);
    }
}

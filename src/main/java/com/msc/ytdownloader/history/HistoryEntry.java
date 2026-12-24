package com.msc.ytdownloader.history;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** Un téléchargement terminé, conservé dans l'historique. */
@Entity
@Table(name = "history", indexes = @Index(name = "idx_history_finished", columnList = "finishedAt"))
public class HistoryEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 2000)
    private String url;

    /** Numéro dans la playlist, pour les sites sans lien direct par vidéo. */
    private Integer playlistItem;

    @Column(length = 300)
    private String folder;

    @Column(length = 500)
    private String title;

    @Column(length = 2000)
    private String thumbnailUrl;

    /** Options de format, en JSON, pour pouvoir retélécharger à l'identique. */
    @Column(length = 1000)
    private String optionsJson;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(length = 2000)
    private String filePath;

    private Long fileSize;

    @Column(length = 2000)
    private String error;

    private Instant startedAt;

    @Column(nullable = false)
    private Instant finishedAt;

    protected HistoryEntry() {
    }

    HistoryEntry(String url, Integer playlistItem, String folder, String title, String thumbnailUrl,
            String optionsJson, String status, String filePath, Long fileSize, String error, Instant startedAt,
            Instant finishedAt) {
        this.url = url;
        this.playlistItem = playlistItem;
        this.folder = folder;
        this.title = title;
        this.thumbnailUrl = thumbnailUrl;
        this.optionsJson = optionsJson;
        this.status = status;
        this.filePath = filePath;
        this.fileSize = fileSize;
        this.error = error;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
    }

    public Long getId() {
        return id;
    }

    public String getUrl() {
        return url;
    }

    public Integer getPlaylistItem() {
        return playlistItem;
    }

    public String getFolder() {
        return folder;
    }

    public String getTitle() {
        return title;
    }

    public String getThumbnailUrl() {
        return thumbnailUrl;
    }

    public String getOptionsJson() {
        return optionsJson;
    }

    public String getStatus() {
        return status;
    }

    public String getFilePath() {
        return filePath;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public String getError() {
        return error;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}

package com.msc.ytdownloader.history;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.msc.ytdownloader.job.JobFinishedEvent;
import com.msc.ytdownloader.ytdlp.FormatOptions;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Garde la trace des téléchargements terminés dans une petite base locale (H2). */
@Service
public class HistoryService {

    private static final Logger log = LoggerFactory.getLogger(HistoryService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final HistoryRepository repository;
    private final ObjectMapper objectMapper;

    public HistoryService(HistoryRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @EventListener
    @Transactional
    public void onJobFinished(JobFinishedEvent event) {
        Long size = null;
        if (event.file() != null) {
            try {
                size = Files.size(event.file());
            } catch (IOException e) {
                log.debug("Taille inconnue pour {}", event.file());
            }
        }
        repository.save(new HistoryEntry(
                event.target().url(),
                event.target().playlistItem(),
                event.target().subfolder(),
                truncate(event.title(), 500),
                truncate(event.thumbnailUrl(), 2000),
                objectMapper.writeValueAsString(event.options()),
                event.status().name(),
                event.file() == null ? null : event.file().toString(),
                size,
                truncate(event.error(), 2000),
                event.startedAt(),
                Instant.now()));
    }

    @Transactional(readOnly = true)
    public HistoryPage list(String query, int page, int size) {
        PageRequest request = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE));
        Slice<HistoryEntry> slice = query == null || query.isBlank()
                ? repository.findAllByOrderByFinishedAtDescIdDesc(request)
                : repository.search(query.strip(), request);
        return new HistoryPage(slice.map(this::view).getContent(), slice.hasNext());
    }

    /** Le fichier d'une ligne de l'historique, s'il existe toujours. */
    @Transactional(readOnly = true)
    public Optional<Path> file(long id) {
        return repository.findById(id)
                .map(HistoryEntry::getFilePath)
                .map(Path::of)
                .filter(Files::isRegularFile);
    }

    /** Retire une ligne de l'historique. Le fichier téléchargé n'est pas supprimé. */
    @Transactional
    public boolean delete(long id) {
        if (!repository.existsById(id)) {
            return false;
        }
        repository.deleteById(id);
        return true;
    }

    /** Vide l'historique. Les fichiers téléchargés ne sont pas supprimés. */
    @Transactional
    public void clear() {
        repository.deleteAllInBatch();
    }

    private HistoryView view(HistoryEntry entry) {
        Path file = entry.getFilePath() == null ? null : Path.of(entry.getFilePath());
        return new HistoryView(
                entry.getId(),
                entry.getUrl(),
                entry.getPlaylistItem(),
                entry.getFolder(),
                entry.getTitle(),
                entry.getThumbnailUrl(),
                options(entry.getOptionsJson()),
                entry.getStatus(),
                file == null ? null : file.getFileName().toString(),
                entry.getFileSize(),
                file != null && Files.isRegularFile(file),
                entry.getError(),
                entry.getFinishedAt());
    }

    private FormatOptions options(String json) {
        if (json == null) {
            return FormatOptions.auto();
        }
        try {
            return objectMapper.readValue(json, FormatOptions.class);
        } catch (JacksonException | IllegalArgumentException e) {
            return FormatOptions.auto();
        }
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}

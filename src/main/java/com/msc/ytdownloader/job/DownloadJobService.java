package com.msc.ytdownloader.job;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.msc.ytdownloader.ytdlp.DownloadEvent;
import com.msc.ytdownloader.ytdlp.DownloadTarget;
import com.msc.ytdownloader.ytdlp.FormatOptions;
import com.msc.ytdownloader.ytdlp.YtDlpException;
import com.msc.ytdownloader.ytdlp.YtDlpService;

/**
 * Lance les téléchargements en arrière-plan et diffuse leur avancement en direct
 * (Server-Sent Events) à toutes les pages ouvertes.
 */
@Service
public class DownloadJobService implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(DownloadJobService.class);

    /** Deux téléchargements à la fois : au-delà, les sites ralentissent ou bloquent. */
    private static final int PARALLEL_DOWNLOADS = 2;

    private final YtDlpService ytDlp;
    private final ApplicationEventPublisher events;
    private final ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_DOWNLOADS,
            Thread.ofVirtual().name("download-", 1).factory());
    private final Map<String, DownloadJob> jobs = new ConcurrentHashMap<>();
    private final List<SseEmitter> subscribers = new CopyOnWriteArrayList<>();

    public DownloadJobService(YtDlpService ytDlp, ApplicationEventPublisher events) {
        this.ytDlp = ytDlp;
        this.events = events;
    }

    public JobView submit(DownloadTarget target, String title, String thumbnailUrl, FormatOptions options) {
        DownloadJob job = new DownloadJob(UUID.randomUUID().toString(), target, title, thumbnailUrl, options);
        jobs.put(job.id(), job);
        broadcast(job);
        executor.submit(() -> run(job));
        return job.view();
    }

    public List<JobView> list() {
        return jobs.values().stream()
                .map(DownloadJob::view)
                .sorted(Comparator.comparing(JobView::createdAt).reversed())
                .toList();
    }

    public boolean cancel(String id) {
        DownloadJob job = jobs.get(id);
        if (job == null || !job.cancel()) {
            return false;
        }
        broadcast(job);
        return true;
    }

    /** Retire de la liste les téléchargements terminés. */
    public void clearFinished() {
        jobs.values().removeIf(job -> job.status().finished());
        subscribers.forEach(emitter -> send(emitter, "cleared", Map.of()));
    }

    public Optional<Path> file(String id) {
        return Optional.ofNullable(jobs.get(id)).map(DownloadJob::file);
    }

    /** Une page s'abonne : elle reçoit d'abord l'état de tous les téléchargements, puis chaque changement. */
    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L); // pas d'expiration : la page reste ouverte
        subscribers.add(emitter);
        emitter.onCompletion(() -> subscribers.remove(emitter));
        emitter.onTimeout(() -> subscribers.remove(emitter));
        emitter.onError(e -> subscribers.remove(emitter));
        list().reversed().forEach(view -> send(emitter, "job", view));
        return emitter;
    }

    private void run(DownloadJob job) {
        if (job.status() == JobStatus.CANCELLED) {
            return;
        }
        try {
            Path file = ytDlp.download(job.target(), job.options(), event -> {
                switch (event) {
                    case DownloadEvent.Progress p -> job.progress(p.progress());
                    case DownloadEvent.PostProcessing p -> job.postProcessing(p.step());
                }
                broadcast(job);
            }, process -> {
                if (job.start(process)) {
                    broadcast(job);
                }
            });
            if (job.status() != JobStatus.CANCELLED) {
                job.done(file);
            }
        } catch (YtDlpException e) {
            job.failed(e.getMessage());
        } catch (RuntimeException e) {
            log.error("Téléchargement {} en échec", job.target().url(), e);
            job.failed("Erreur inattendue : " + e.getMessage());
        }
        broadcast(job);
        if (job.status() != JobStatus.CANCELLED) {
            events.publishEvent(new JobFinishedEvent(job.target(), job.title(), job.thumbnailUrl(), job.options(),
                    job.status(), job.file(), job.error(), job.createdAt()));
        }
    }

    private void broadcast(DownloadJob job) {
        JobView view = job.view();
        subscribers.forEach(emitter -> send(emitter, "job", view));
    }

    private void send(SseEmitter emitter, String name, Object data) {
        try {
            synchronized (emitter) {
                emitter.send(SseEmitter.event().name(name).data(data));
            }
        } catch (IOException | IllegalStateException e) {
            subscribers.remove(emitter); // page fermée
        }
    }

    @Override
    public void destroy() {
        jobs.values().forEach(DownloadJob::cancel);
        executor.shutdownNow();
    }
}

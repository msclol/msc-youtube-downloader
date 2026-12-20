package com.msc.ytdownloader.config;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Trouve un exécutable (yt-dlp, ffmpeg...) à partir d'un nom ou d'un chemin.
 * <p>
 * Une application lancée hors d'un terminal sur Mac n'hérite pas toujours du PATH
 * de Homebrew : on ajoute donc ses dossiers habituels à la recherche.
 */
public final class ExecutableResolver {

    private static final List<String> EXTRA_DIRS = List.of("/opt/homebrew/bin", "/usr/local/bin", "/usr/bin");

    private ExecutableResolver() {
    }

    public static Optional<Path> resolve(String nameOrPath) {
        if (nameOrPath == null || nameOrPath.isBlank()) {
            return Optional.empty();
        }
        Path direct = Path.of(nameOrPath);
        if (direct.isAbsolute() || nameOrPath.contains(File.separator)) {
            return Files.isExecutable(direct) ? Optional.of(direct) : Optional.empty();
        }
        List<String> dirs = new ArrayList<>();
        String path = System.getenv("PATH");
        if (path != null) {
            dirs.addAll(List.of(path.split(File.pathSeparator)));
        }
        dirs.addAll(EXTRA_DIRS);
        return dirs.stream()
                .filter(dir -> !dir.isBlank())
                .map(dir -> Path.of(dir, nameOrPath))
                .filter(Files::isExecutable)
                .findFirst();
    }
}

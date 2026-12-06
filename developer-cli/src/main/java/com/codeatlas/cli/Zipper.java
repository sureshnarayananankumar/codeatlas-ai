package com.codeatlas.cli;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Zips indexable source files of a local project, skipping build output, dependencies, VCS data and secrets. */
public final class Zipper {

    static final Set<String> SKIP_DIRS = Set.of(".git", "node_modules", "target", "build", "dist", ".idea", ".vscode", "vendor", ".gradle", "__pycache__", ".venv", "venv", "coverage", ".angular");
    static final Set<String> SKIP_FILES = Set.of(".env", ".env.local", "id_rsa", "id_ed25519", "credentials.json", "secrets.json");
    static final long MAX_FILE = 200 * 1024;

    private Zipper() {
    }

    public record Result(byte[] zip, int files, long bytes) {
    }

    public static boolean indexable(Path rel) {
        for (Path part : rel) if (SKIP_DIRS.contains(part.toString())) return false;
        String name = rel.getFileName().toString().toLowerCase();
        if (SKIP_FILES.contains(name) || name.endsWith(".pem") || name.endsWith(".key") || name.endsWith(".p12")) return false;
        return name.matches(".*\\.(java|kt|ts|tsx|js|jsx|py|go|rb|rs|cs|php|sql|md|yml|yaml|xml|gradle|properties|html|scss|css|json)$") || name.equals("dockerfile");
    }

    public static Result zip(Path root, int maxFiles) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int n = 0;
        long bytes = 0;
        try (ZipOutputStream zos = new ZipOutputStream(bos); Stream<Path> walk = Files.walk(root)) {
            List<Path> files = walk.filter(Files::isRegularFile).filter(p -> indexable(root.relativize(p))).sorted().toList();
            for (Path p : files) {
                if (n >= maxFiles) break;
                if (Files.size(p) > MAX_FILE) continue;
                byte[] data = Files.readAllBytes(p);
                zos.putNextEntry(new ZipEntry(root.relativize(p).toString().replace('\\', '/')));
                zos.write(data);
                zos.closeEntry();
                n++;
                bytes += data.length;
            }
        }
        return new Result(bos.toByteArray(), n, bytes);
    }
}

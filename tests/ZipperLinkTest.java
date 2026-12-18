import com.o360.sastplugin.scanners.Zipper;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Link test: a project is packed without its symbolic links. Neither a link nor anything it
 * points to may reach the archive that is uploaded for a scan, and no hash is taken of it.
 *
 * Plain Java, run with tests/run_link_test.sh. Builds a temporary project with two normal files,
 * a link to a file outside the project, a link to a directory outside the project and a link to
 * a file inside it, then runs Zipper.zipProject and Zipper.computeFileHashes.
 */
public class ZipperLinkTest {

    private static final String OUTSIDE_FILE_TEXT = "OUTSIDE-FILE-TEXT-5f1c2a";
    private static final String OUTSIDE_DIR_TEXT = "OUTSIDE-DIR-TEXT-9d3e7b";
    private static final List<String> NORMAL_FILES = Arrays.asList("App.java", "src/Util.java");

    private static final List<String> problems = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Path base = Files.createTempDirectory("o360-links-");
        try {
            Path project = base.resolve("project");
            Path outside = base.resolve("outside");
            Files.createDirectories(project.resolve("src"));
            Files.createDirectories(outside.resolve("private-dir"));
            write(project.resolve("App.java"), "class App {}\n");
            write(project.resolve("src").resolve("Util.java"), "class Util {}\n");
            write(outside.resolve("private.txt"), OUTSIDE_FILE_TEXT + "\n");
            write(outside.resolve("private-dir").resolve("key.txt"), OUTSIDE_DIR_TEXT + "\n");

            Path opened = base.resolve("opened-project");
            try {
                Files.createSymbolicLink(project.resolve("link-to-file.txt"), outside.resolve("private.txt"));
                Files.createSymbolicLink(project.resolve("link-to-dir"), outside.resolve("private-dir"));
                Files.createSymbolicLink(project.resolve("link-inside.java"), project.resolve("App.java"));
                Files.createSymbolicLink(opened, project);
            } catch (IOException | UnsupportedOperationException e) {
                System.out.println("link test skipped: symbolic links cannot be created on this machine (" + e + ")");
                return;
            }
            if (File.separatorChar == '\\') {
                // A junction is the directory link that Windows allows without special rights.
                Process mklink = new ProcessBuilder("cmd", "/c", "mklink", "/J",
                        project.resolve("link-junction").toString(), outside.resolve("private-dir").toString())
                        .redirectErrorStream(true).start();
                try (InputStream output = mklink.getInputStream()) {
                    output.readAllBytes();
                }
                mklink.waitFor();
            }

            checkArchive("project with links", project);
            checkArchive("project folder opened through a link", opened);
            checkHashes(project);
        } finally {
            deleteTree(base);
        }

        if (!problems.isEmpty()) {
            System.err.println("link test failed: " + String.join("; ", problems));
            System.exit(1);
        }
        System.out.println("link test passed: archive and hashes hold " + NORMAL_FILES + " only");
    }

    private static void checkArchive(String what, Path projectDir) throws IOException {
        File archive = Zipper.zipProject(projectDir.toString(), null);
        try {
            String raw = new String(Files.readAllBytes(archive.toPath()), StandardCharsets.ISO_8859_1);
            if (raw.contains(OUTSIDE_FILE_TEXT) || raw.contains(OUTSIDE_DIR_TEXT)) {
                problems.add(what + ": the archive holds text of a file outside the project");
            }
            Map<String, String> entries = new TreeMap<>();
            try (ZipFile zip = new ZipFile(archive)) {
                for (ZipEntry entry : Collections.list(zip.entries())) {
                    try (InputStream in = zip.getInputStream(entry)) {
                        entries.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                if (entry.getValue().contains(OUTSIDE_FILE_TEXT) || entry.getValue().contains(OUTSIDE_DIR_TEXT)) {
                    problems.add(what + ": entry " + entry.getKey() + " holds text of a file outside the project");
                }
                if (entry.getKey().startsWith("link-")) {
                    problems.add(what + ": the archive has an entry for a link: " + entry.getKey());
                }
            }
            if (!new TreeSet<>(NORMAL_FILES).equals(new TreeSet<>(entries.keySet()))) {
                problems.add(what + ": archive entries are " + entries.keySet() + ", expected " + NORMAL_FILES);
            }
        } finally {
            Files.deleteIfExists(archive.toPath());
        }
    }

    private static void checkHashes(Path projectDir) {
        Map<String, String> hashes = Zipper.computeFileHashes(projectDir.toString());
        if (!new TreeSet<>(NORMAL_FILES).equals(new TreeSet<>(hashes.keySet()))) {
            problems.add("hashes were taken of " + new TreeSet<>(hashes.keySet()) + ", expected " + NORMAL_FILES);
        }
    }

    private static void write(Path file, String text) throws IOException {
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    private static void deleteTree(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Test helper: zips a directory into a jar. `jar` is not on PATH in this shell. */
public final class MakeJar {

    public static void main(String[] args) throws IOException {
        Path dir = Path.of(args[0]);
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(Path.of(args[1])));
             Stream<Path> walk = Files.walk(dir)) {
            List<Path> files = walk.filter(Files::isRegularFile).toList();
            for (Path path : files) {
                String name = dir.relativize(path).toString().replace(File.separatorChar, '/');
                out.putNextEntry(new ZipEntry(name));
                out.write(Files.readAllBytes(path));
                out.closeEntry();
            }
        }
    }

    private static final class File {
        static final char separatorChar = java.io.File.separatorChar;
    }
}

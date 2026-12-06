package ma.smartgeo.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Message attachments (and voice messages, mission photos), saved in uploads/<random-id>/<file-name>.
 * Only safe file types are accepted, and names are cleaned (no "../" tricks).
 */
@Service
public class FileStorageService {

    private static final Set<String> ALLOWED_EXTENSIONS =
            Set.of("pdf", "png", "jpg", "jpeg", "gif", "webp", "doc", "docx", "xls", "xlsx", "txt",
                    "m4a", "aac", "mp3", "ogg", "webm");   // + voice messages
    private static final Pattern FOLDER = Pattern.compile("^[0-9a-f-]{36}$");
    private static final Pattern SAFE_NAME = Pattern.compile("^[A-Za-z0-9._-]+$");

    private final Path root;

    public FileStorageService(@Value("${smartgeo.upload-dir:uploads}") String uploadDir) {
        this.root = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    /** Saves the file and returns its URL, e.g. "/api/files/<id>/pv.pdf". */
    public String store(MultipartFile file) {
        String original = file.getOriginalFilename() == null ? "fichier" : file.getOriginalFilename();
        original = original.substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1);
        String safeName = original.replaceAll("[^A-Za-z0-9._-]", "_");
        int dot = safeName.lastIndexOf('.');
        String extension = dot < 0 ? "" : safeName.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(extension) || safeName.contains("..")) {
            throw new IllegalArgumentException("Type de fichier non autorisé (PDF, images, Word, Excel, texte ou message vocal).");
        }

        String folder = UUID.randomUUID().toString();
        try {
            Path target = root.resolve(folder);
            Files.createDirectories(target);
            file.transferTo(target.resolve(safeName));
        } catch (IOException e) {
            throw new UncheckedIOException("Impossible d'enregistrer le fichier.", e);
        }
        return "/api/files/" + folder + "/" + safeName;
    }

    /** Finds a saved file, refusing anything outside the uploads folder. */
    public Path load(String folder, String name) {
        if (!FOLDER.matcher(folder).matches() || !SAFE_NAME.matcher(name).matches() || name.contains("..")) {
            throw new NoSuchElementException("Fichier introuvable.");
        }
        Path path = root.resolve(folder).resolve(name).normalize();
        if (!path.startsWith(root) || !Files.isRegularFile(path)) {
            throw new NoSuchElementException("Fichier introuvable.");
        }
        return path;
    }
}
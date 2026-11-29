package com.assurcy2000.util;

import com.assurcy2000.dto.request.UploadedFile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

/**
 * Stockage des pièces justificatives des sinistres sur le disque.
 * <p>
 * Le dossier racine vient de {@code app.uploads-dir} dans {@code application.properties}
 * (avant : {@code AppConfig.uploadsDir()}). Spring crée une seule instance : on l'injecte
 * dans les services qui en ont besoin, au lieu de faire {@code new AttachmentStorage()}.
 * <p>
 * Les méthodes statiques ({@link #detect}, constantes) sont utilisées par {@code Validation}.
 */
@Component
public class AttachmentStorage {

    /** Taille maximale d'un fichier : 5 Mo. */
    public static final long MAX_SIZE = 5L * 1024 * 1024;
    /** Nombre maximal de pièces par sinistre. */
    public static final int MAX_FILES = 5;

    /** Types de fichiers acceptés, reconnus par leurs premiers octets (pas par l'extension). */
    public enum Kind {
        PDF("application/pdf", "pdf", new byte[] {'%', 'P', 'D', 'F', '-'}),
        JPEG("image/jpeg", "jpg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
        PNG("image/png", "png", new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});

        private final String mimeType;
        private final String extension;
        private final byte[] signature;

        Kind(String mimeType, String extension, byte[] signature) {
            this.mimeType = mimeType;
            this.extension = extension;
            this.signature = signature;
        }

        /** @return type MIME envoyé au navigateur */
        public String mimeType() { return mimeType; }
        /** @return extension du fichier enregistré */
        public String extension() { return extension; }
    }

    /** Dossier racine des pièces justificatives. */
    private final Path root;

    /**
     * @param uploadsDir dossier racine, lu dans {@code app.uploads-dir}
     */
    public AttachmentStorage(@Value("${app.uploads-dir}") String uploadsDir) {
        this.root = Path.of(uploadsDir).toAbsolutePath().normalize();
    }

    /**
     * Reconnaît le type d'un fichier d'après ses premiers octets.
     *
     * @param file fichier envoyé
     * @return le type reconnu, ou vide s'il n'est pas accepté
     */
    public static Optional<Kind> detect(UploadedFile file) {
        try (InputStream in = file.open()) {
            byte[] head = in.readNBytes(8);
            for (Kind kind : Kind.values()) {
                if (head.length >= kind.signature.length
                        && Arrays.equals(Arrays.copyOf(head, kind.signature.length), kind.signature)) {
                    return Optional.of(kind);
                }
            }
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture du fichier envoyé impossible", e);
        }
    }

    /**
     * Enregistre un fichier sous un nom aléatoire.
     *
     * @param claimId identifiant du sinistre
     * @param kind    type du fichier
     * @param file    fichier envoyé
     * @return chemin relatif enregistré en base
     */
    public String store(Long claimId, Kind kind, UploadedFile file) {
        String relative = "claims/" + claimId + "/" + UUID.randomUUID() + "." + kind.extension();
        Path target = resolve(relative);
        try (InputStream in = file.open()) {
            Files.createDirectories(target.getParent());
            Files.copy(in, target);
            return relative;
        } catch (IOException e) {
            throw new UncheckedIOException("Enregistrement de la pièce justificative impossible", e);
        }
    }

    /**
     * Chemin absolu d'une pièce, en refusant tout chemin qui sortirait du dossier racine.
     *
     * @param relative chemin relatif enregistré en base
     * @return le chemin absolu
     */
    public Path resolve(String relative) {
        Path path = root.resolve(relative).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Chemin de pièce justificative invalide : " + relative);
        }
        return path;
    }

    /**
     * Supprime un fichier sans lever d'erreur.
     *
     * @param relative chemin relatif enregistré en base
     */
    public void deleteQuietly(String relative) {
        try {
            Files.deleteIfExists(resolve(relative));
        } catch (IOException | IllegalArgumentException ignored) {
            // fichier orphelin : sans conséquence pour les données
        }
    }
}

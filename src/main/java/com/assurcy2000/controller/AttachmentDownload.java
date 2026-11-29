package com.assurcy2000.controller;

import com.assurcy2000.model.ClaimAttachment;
import com.assurcy2000.service.exceptions.NotFoundException;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Envoi d'une pièce justificative au navigateur, partagé par les contrôleurs client et agent.
 * Reprend {@code BaseServlet.sendAttachment}.
 */
public final class AttachmentDownload {

    private AttachmentDownload() { }

    /**
     * Écrit le fichier dans la réponse. Le navigateur l'affiche (PDF, image) au lieu de le télécharger.
     * <p>
     * Sécurité : le type MIME vient de la détection faite à l'envoi (pas du nom de fichier),
     * {@code nosniff} empêche le navigateur de le deviner autrement, et {@code sandbox} empêche
     * tout script contenu dans le fichier de s'exécuter.
     *
     * @param response   réponse HTTP
     * @param attachment pièce justificative (nom, type MIME)
     * @param file       fichier sur le disque
     * @throws IOException       en cas d'erreur de lecture ou d'écriture
     * @throws NotFoundException si le fichier n'existe plus sur le disque
     */
    public static void send(HttpServletResponse response, ClaimAttachment attachment, Path file) throws IOException {
        if (!Files.isRegularFile(file)) throw new NotFoundException("Fichier introuvable.");
        String name = attachment.getFileName();
        String ascii = name.replaceAll("[^A-Za-z0-9._-]", "_");
        String utf8 = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType(attachment.getMimeType());
        response.setContentLengthLong(Files.size(file));
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Security-Policy", "sandbox");
        response.setHeader("Content-Disposition", "inline; filename=\"" + ascii + "\"; filename*=UTF-8''" + utf8);
        Files.copy(file, response.getOutputStream());
    }
}

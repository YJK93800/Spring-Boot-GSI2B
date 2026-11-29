package com.assurcy2000.util;

import com.assurcy2000.service.exceptions.NotFoundException;

/**
 * Lecture d'un identifiant passé dans l'URL ou un formulaire (remplace {@code BaseServlet.idParam}).
 * <p>
 * On reçoit le paramètre en {@code String} plutôt qu'en {@code Long} : un id absent ou invalide
 * ({@code ?id=abc}) donne alors une page 404 « introuvable », comme dans la version JEE,
 * au lieu d'une erreur 400 de Spring.
 */
public final class Ids {

    private Ids() { }

    /**
     * @param raw valeur du paramètre (peut être {@code null})
     * @return l'identifiant
     * @throws NotFoundException si la valeur est absente ou n'est pas un nombre
     */
    public static Long required(String raw) {
        try {
            return Long.valueOf(Strings.trimToEmpty(raw));
        } catch (NumberFormatException e) {
            throw new NotFoundException("Ressource introuvable.");
        }
    }

    /**
     * Identifiant facultatif (remplace {@code BaseServlet.optionalIdParam}).
     *
     * @param raw valeur du paramètre (peut être {@code null})
     * @return l'identifiant, ou {@code null} si le paramètre est absent ou vide
     * @throws NotFoundException si la valeur est présente mais n'est pas un nombre
     */
    public static Long optional(String raw) {
        return Strings.trimToEmpty(raw).isEmpty() ? null : required(raw);
    }

    /**
     * Valeur d'enum facultative (ex. le filtre {@code ?status=ACCEPTE}) ; remplace {@code RequestParams.optionalEnum}.
     *
     * @param raw  valeur du paramètre (peut être {@code null})
     * @param type classe de l'enum
     * @param <E>  type de l'enum
     * @return la valeur, ou {@code null} si elle est absente ou inconnue
     */
    public static <E extends Enum<E>> E optionalEnum(String raw, Class<E> type) {
        String value = Strings.trimToEmpty(raw);
        if (value.isEmpty()) return null;
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

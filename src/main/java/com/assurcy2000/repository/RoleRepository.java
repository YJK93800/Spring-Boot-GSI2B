package com.assurcy2000.repository;

import com.assurcy2000.model.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Accès aux rôles ({@link Role}). Remplace {@code RoleDao}.
 */
public interface RoleRepository extends JpaRepository<Role, Long> {

    /**
     * Requête générée par Spring d'après le nom de la méthode ({@code where r.name = ?}).
     *
     * @param name nom du rôle ({@link Role#CLIENT}, {@link Role#AGENT} ou {@link Role#ADMIN})
     * @return le rôle, ou vide s'il n'existe pas
     */
    Optional<Role> findByName(String name);
}

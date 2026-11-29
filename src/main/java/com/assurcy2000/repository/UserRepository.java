package com.assurcy2000.repository;

import com.assurcy2000.model.Role;
import com.assurcy2000.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Accès aux utilisateurs ({@link User}). Remplace {@code UserDao}.
 * <p>
 * {@link JpaRepository} fournit déjà {@code save}, {@code findById}, {@code findAll},
 * {@code delete}, {@code count}… Spring génère l'implémentation au démarrage.
 * Les requêtes qui chargent aussi le rôle ({@code join fetch}) sont écrites avec {@code @Query},
 * car les JSP lisent le rôle après la fin de la transaction.
 * <p>
 * Les emails doivent être passés en minuscules et sans espaces autour (c'est le service qui le fait).
 */
public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * Utilisateur avec son rôle (remplace {@code UserDao.findById}).
     *
     * @param id identifiant de l'utilisateur
     * @return l'utilisateur, ou vide s'il n'existe pas
     */
    @Query("select u from User u join fetch u.role where u.id = :id")
    Optional<User> findWithRoleById(@Param("id") Long id);

    /**
     * Utilisateur avec son rôle, par son email (connexion).
     *
     * @param email email déjà en minuscules et sans espaces autour
     * @return l'utilisateur, ou vide si aucun compte n'a cet email
     */
    @Query("select u from User u join fetch u.role where u.email = :email")
    Optional<User> findByEmail(@Param("email") String email);

    /**
     * Requête générée par Spring d'après le nom de la méthode.
     *
     * @param email email déjà en minuscules et sans espaces autour
     * @return {@code true} si un compte utilise déjà cet email
     */
    boolean existsByEmail(String email);

    /**
     * Tous les utilisateurs avec leur rôle, triés par nom puis prénom (remplace {@code UserDao.findAll}).
     *
     * @return tous les utilisateurs
     */
    @Query("select u from User u join fetch u.role order by u.lastName, u.firstName")
    List<User> findAllWithRole();

    /**
     * Utilisateurs ayant un rôle donné, triés par nom.
     *
     * @param roleName nom du rôle ({@link Role#CLIENT}, {@link Role#AGENT} ou {@link Role#ADMIN})
     * @return les utilisateurs de ce rôle
     */
    @Query("select u from User u join fetch u.role r where r.name = :role order by u.lastName")
    List<User> findByRole(@Param("role") String roleName);

    /**
     * Nombre d'utilisateurs ayant ce rôle. Requête générée d'après le nom ({@code role.name}).
     *
     * @param roleName nom du rôle
     * @return le nombre d'utilisateurs
     */
    long countByRoleName(String roleName);

    /**
     * Utilisateurs d'un rôle dont le prénom, le nom, « prénom nom », l'email ou le téléphone
     * correspond au motif. Utiliser plutôt {@link #searchClients}.
     *
     * @param role    nom du rôle
     * @param pattern motif {@code like} en minuscules (ex. {@code "%dupont%"}), ou {@code null} pour tous
     * @return les utilisateurs trouvés, triés par nom puis prénom
     */
    @Query("""
            select u from User u join fetch u.role r
            where r.name = :role
              and (:pattern is null
                   or lower(u.firstName) like :pattern
                   or lower(u.lastName) like :pattern
                   or lower(u.email) like :pattern
                   or lower(concat(u.firstName, ' ', u.lastName)) like :pattern
                   or u.phone like :pattern)
            order by u.lastName, u.firstName
            """)
    List<User> searchByRole(@Param("role") String role, @Param("pattern") String pattern);

    /**
     * Clients correspondant au mot-clé (sans tenir compte de la casse). Mot-clé vide : tous les clients.
     *
     * @param keyword mot-clé recherché ({@code null} ou vide : tous les clients)
     * @return les clients trouvés, triés par nom puis prénom
     */
    default List<User> searchClients(String keyword) {
        String k = keyword == null ? "" : keyword.trim().toLowerCase();
        return searchByRole(Role.CLIENT, k.isEmpty() ? null : "%" + k + "%");
    }
}

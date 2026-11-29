package com.assurcy2000.service;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.UpdateProfileRequest;
import com.assurcy2000.model.Role;
import com.assurcy2000.model.User;
import com.assurcy2000.repository.RoleRepository;
import com.assurcy2000.repository.UserRepository;
import com.assurcy2000.security.Passwords;
import com.assurcy2000.security.Policy;
import com.assurcy2000.service.exceptions.ForbiddenException;
import com.assurcy2000.service.exceptions.NotFoundException;
import com.assurcy2000.service.exceptions.ValidationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

import static com.assurcy2000.security.Permission.*;

/**
 * Comptes utilisateurs : profil de l'utilisateur connecté (coordonnées, mot de passe) et gestion
 * des comptes par l'administrateur (activation, rôle, nom).
 * <p>
 * Les droits sont vérifiés ici ({@code Policy}). On ne peut pas modifier son propre compte depuis
 * les pages d'administration : on passe par son profil.
 * <p>
 * Transactions : {@code @Transactional} sur les méthodes, sauf {@link #changePassword}, qui hache le
 * nouveau mot de passe hors transaction (calcul BCrypt lent) puis utilise un {@link TransactionTemplate},
 * comme {@code AuthService.register}.
 */
@Service
public class UserService {

    private static final String EMAIL_TAKEN = "Cet email est déjà utilisé.";

    private final UserRepository users;
    private final RoleRepository roles;
    private final TransactionTemplate tx;

    /**
     * Spring appelle ce constructeur et lui passe les beans (injection par constructeur).
     *
     * @param users     repository des utilisateurs
     * @param roles     repository des rôles
     * @param txManager gestionnaire de transactions configuré par Spring Boot
     */
    public UserService(UserRepository users, RoleRepository roles, PlatformTransactionManager txManager) {
        this.users = users;
        this.roles = roles;
        this.tx = new TransactionTemplate(txManager);
    }

    /**
     * Tous les comptes, avec leur rôle, triés par nom (page {@code /admin/users}).
     *
     * @param actor administrateur connecté
     * @return tous les utilisateurs
     * @throws ForbiddenException si l'utilisateur n'a pas le droit {@code USER_MANAGE}
     */
    @Transactional(readOnly = true)
    public List<User> listAll(SessionUser actor) {
        Policy.require(actor, USER_MANAGE);
        return users.findAllWithRole();
    }

    /**
     * Tous les clients, triés par nom.
     *
     * @param actor agent ou administrateur connecté
     * @return les clients
     * @throws ForbiddenException si l'utilisateur n'a pas le droit {@code CLIENT_READ}
     */
    @Transactional(readOnly = true)
    public List<User> listClients(SessionUser actor) {
        Policy.require(actor, CLIENT_READ);
        return users.findByRole(Role.CLIENT);
    }

    /**
     * Un compte, si l'utilisateur a le droit de le voir : le sien, n'importe lequel pour l'admin,
     * un client pour l'agent. Sinon « introuvable », pour ne pas révéler qu'il existe.
     *
     * @param actor utilisateur connecté
     * @param id    identifiant du compte
     * @return le compte, avec son rôle
     * @throws NotFoundException si le compte n'existe pas ou si l'utilisateur ne peut pas le voir
     */
    @Transactional(readOnly = true)
    public User getById(SessionUser actor, Long id) {
        Policy.requireLoggedIn(actor);
        User user = findOrThrow(id);
        if (actor.id().equals(id)) return user;
        if (Policy.can(actor, USER_MANAGE)) return user;
        if (Policy.can(actor, CLIENT_READ) && user.isClient()) return user;
        throw new NotFoundException("Utilisateur introuvable.");
    }

    /**
     * Change le mot de passe de l'utilisateur connecté, après vérification de l'ancien.
     * Le format du nouveau mot de passe est vérifié avant, par le contrôleur ({@code Validation}).
     *
     * @param actor       utilisateur connecté
     * @param oldPassword mot de passe actuel saisi
     * @param newPassword nouveau mot de passe
     * @throws ValidationException si le mot de passe actuel est incorrect
     */
    public void changePassword(SessionUser actor, String oldPassword, String newPassword) {
        Policy.requireLoggedIn(actor);
        String newHash = Passwords.hash(newPassword); // calcul lent : hors transaction
        tx.executeWithoutResult(status -> {
            User user = findOrThrow(actor.id());
            if (!Passwords.matches(oldPassword, user.getPassword())) {
                throw new ValidationException(Map.of("oldPassword", "Le mot de passe actuel est incorrect."));
            }
            user.setPassword(newHash);
            users.save(user);
        });
    }

    /**
     * Met à jour les coordonnées de l'utilisateur connecté (email, date de naissance, téléphone, adresse).
     * Le nom et le prénom ne se modifient pas ici.
     *
     * @param actor utilisateur connecté
     * @param req   saisie déjà vérifiée et nettoyée par le contrôleur
     * @return le compte mis à jour, avec son rôle
     * @throws ValidationException si l'email est déjà utilisé par un autre compte
     */
    @Transactional
    public User updateInfos(SessionUser actor, UpdateProfileRequest req) {
        Policy.requireLoggedIn(actor);
        User user = findOrThrow(actor.id());
        boolean emailTaken = users.findByEmail(req.email())
                .filter(other -> !other.getId().equals(user.getId()))
                .isPresent();
        if (emailTaken) {
            throw new ValidationException(Map.of("email", EMAIL_TAKEN));
        }
        user.setEmail(req.email());
        user.setBirthDate(req.birthDate());
        user.setPhone(req.phone());
        user.setAddress(req.address());
        try {
            // saveAndFlush : envoie l'UPDATE tout de suite, pour attraper ici la contrainte UNIQUE
            // (deux comptes qui prennent le même email en même temps) au lieu de la recevoir au commit
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new ValidationException(Map.of("email", EMAIL_TAKEN));
        }
    }

    /**
     * Active ou désactive un compte (un compte désactivé ne peut plus se connecter).
     *
     * @param actor  administrateur connecté
     * @param userId compte à modifier (pas le sien)
     * @param active {@code true} pour activer, {@code false} pour désactiver
     * @return le compte modifié
     * @throws ForbiddenException  si l'utilisateur n'a pas le droit {@code USER_MANAGE}
     * @throws ValidationException s'il s'agit de son propre compte
     */
    @Transactional
    public User setActive(SessionUser actor, Long userId, boolean active) {
        Policy.require(actor, USER_MANAGE);
        forbidSelf(actor, userId);
        User user = findOrThrow(userId);
        user.setActive(active);
        return users.save(user);
    }

    /**
     * Change le rôle d'un compte.
     *
     * @param actor    administrateur connecté
     * @param userId   compte à modifier (pas le sien)
     * @param roleName nouveau rôle ({@link Role#CLIENT}, {@link Role#AGENT} ou {@link Role#ADMIN})
     * @return le compte modifié
     * @throws ForbiddenException  si l'utilisateur n'a pas le droit {@code USER_MANAGE}
     * @throws ValidationException s'il s'agit de son propre compte ou si le rôle est inconnu
     */
    @Transactional
    public User changeRole(SessionUser actor, Long userId, String roleName) {
        Policy.require(actor, USER_MANAGE);
        forbidSelf(actor, userId);
        User user = findOrThrow(userId);
        Role role = roles.findByName(roleName == null ? "" : roleName.trim())
                .orElseThrow(() -> new ValidationException(Map.of("role", "Rôle inconnu.")));
        user.setRole(role);
        return users.save(user);
    }

    /**
     * Corrige le nom et le prénom d'un compte : n'importe lequel pour l'admin, un client pour l'agent.
     *
     * @param actor     administrateur ou agent connecté
     * @param userId    compte à modifier (pas le sien)
     * @param firstName prénom, déjà vérifié par le contrôleur
     * @param lastName  nom, déjà vérifié par le contrôleur
     * @return le compte modifié
     * @throws ForbiddenException  si l'utilisateur n'a ni {@code USER_MANAGE} ni {@code CLIENT_UPDATE}
     * @throws ValidationException s'il s'agit de son propre compte
     * @throws NotFoundException   si le compte n'existe pas, ou si un agent vise un compte qui n'est pas client
     */
    @Transactional
    public User updateName(SessionUser actor, Long userId, String firstName, String lastName) {
        if (!Policy.can(actor, USER_MANAGE) && !Policy.can(actor, CLIENT_UPDATE)) {
            throw new ForbiddenException();
        }
        forbidSelf(actor, userId);
        User user = findOrThrow(userId);
        boolean allowed = Policy.can(actor, USER_MANAGE) || user.isClient();
        if (!allowed) throw new NotFoundException("Utilisateur introuvable.");
        user.setFirstName(firstName);
        user.setLastName(lastName);
        return users.save(user);
    }

    /** Compte avec son rôle, ou « introuvable ». */
    private User findOrThrow(Long id) {
        return users.findWithRoleById(id).orElseThrow(() -> new NotFoundException("Utilisateur introuvable."));
    }

    /** On ne modifie pas son propre compte depuis les pages d'administration. */
    private static void forbidSelf(SessionUser actor, Long targetId) {
        if (actor.id().equals(targetId)) {
            throw new ValidationException(Map.of("user", "Vous ne pouvez pas modifier votre propre compte ici."));
        }
    }
}

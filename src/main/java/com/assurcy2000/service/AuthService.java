package com.assurcy2000.service;

import com.assurcy2000.dto.request.RegisterRequest;
import com.assurcy2000.model.Role;
import com.assurcy2000.model.User;
import com.assurcy2000.repository.RoleRepository;
import com.assurcy2000.repository.UserRepository;
import com.assurcy2000.security.Passwords;
import com.assurcy2000.service.exceptions.AuthException;
import com.assurcy2000.service.exceptions.ValidationException;
import com.assurcy2000.util.Strings;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

/**
 * Inscription et vérification des identifiants.
 * <p>
 * {@link #login} est appelé par Spring Security, via {@code AppAuthenticationProvider}, quand le
 * formulaire de connexion est envoyé : on garde ainsi les mêmes règles et les mêmes messages
 * que dans la version JEE.
 * <p>
 * Le hachage BCrypt est volontairement lent, il est donc fait hors transaction. C'est pour ça que
 * {@link #register} utilise un {@link TransactionTemplate} (même rôle que l'ancien
 * {@code TransactionRunner}) plutôt que {@code @Transactional} sur toute la méthode.
 */
@Service
public class AuthService {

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
    public AuthService(UserRepository users, RoleRepository roles, PlatformTransactionManager txManager) {
        this.users = users;
        this.roles = roles;
        this.tx = new TransactionTemplate(txManager);
    }

    /**
     * Crée un compte client. Le format des champs est vérifié avant, par {@code RegisterController}
     * (classe Validation) ; ici on ne vérifie que ce qui demande la base : l'email déjà utilisé.
     *
     * @param req saisie du formulaire d'inscription, déjà vérifiée par le contrôleur
     * @return le compte client créé
     * @throws ValidationException   si l'email est déjà utilisé
     * @throws IllegalStateException si le rôle {@code CLIENT} n'existe pas en base
     */
    public User register(RegisterRequest req) {
        String email = req.email().trim().toLowerCase();
        String hash = Passwords.hash(req.password()); // calcul lent : hors transaction

        try {
            return tx.execute(status -> {
                if (users.existsByEmail(email)) {
                    throw new ValidationException(Map.of("email", EMAIL_TAKEN));
                }
                Role clientRole = roles.findByName(Role.CLIENT)
                        .orElseThrow(() -> new IllegalStateException("Le rôle CLIENT n'existe pas en base"));

                User user = new User(req.firstName().trim(), req.lastName().trim(), email, hash, clientRole);
                user.setBirthDate(LocalDate.parse(req.birthDate().trim()));
                user.setPhone(Strings.blankToNull(req.phone()));
                user.setAddress(Strings.blankToNull(req.address()));
                return users.save(user);
            });
        } catch (DataIntegrityViolationException e) {
            // deux inscriptions simultanées avec le même email : la contrainte UNIQUE tranche
            throw new ValidationException(Map.of("email", EMAIL_TAKEN));
        }
    }

    /**
     * Vérifie l'email et le mot de passe d'un utilisateur.
     * <p>
     * Le message d'erreur est le même que le compte existe ou non, et le temps de calcul aussi,
     * pour ne pas révéler quels emails sont inscrits. Le compte désactivé n'est signalé qu'après
     * un mot de passe correct.
     *
     * @param email    email saisi (mis en minuscules)
     * @param password mot de passe saisi
     * @return l'utilisateur, avec son rôle chargé
     * @throws AuthException si l'email ou le mot de passe est incorrect, ou si le compte est désactivé
     */
    public User login(String email, String password) {
        String normalizedEmail = Strings.trimToEmpty(email).toLowerCase();
        if (normalizedEmail.isBlank() || password == null || password.isEmpty()) {
            throw new AuthException("Email ou mot de passe incorrect.");
        }

        Optional<User> found = users.findByEmail(normalizedEmail);

        // compte introuvable : même temps de calcul, résultat false
        boolean passwordOk = Passwords.matches(password, found.map(User::getPassword).orElse(null));
        if (found.isEmpty() || !passwordOk) {
            throw new AuthException("Email ou mot de passe incorrect.");
        }

        User user = found.get();
        if (!user.isActive()) {
            throw new AuthException("Ce compte est désactivé. Contactez un administrateur.");
        }
        return user;
    }
}

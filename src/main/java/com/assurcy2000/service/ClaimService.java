package com.assurcy2000.service;

import com.assurcy2000.dto.ClaimSearchResult;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.DeclareClaimRequest;
import com.assurcy2000.dto.request.UploadedFile;
import com.assurcy2000.model.Claim;
import com.assurcy2000.model.ClaimAttachment;
import com.assurcy2000.model.ClaimComment;
import com.assurcy2000.model.ClaimHistory;
import com.assurcy2000.model.Contract;
import com.assurcy2000.model.User;
import com.assurcy2000.model.enums.ClaimStatus;
import com.assurcy2000.model.enums.ContractStatus;
import com.assurcy2000.repository.ClaimAttachmentRepository;
import com.assurcy2000.repository.ClaimCommentRepository;
import com.assurcy2000.repository.ClaimHistoryRepository;
import com.assurcy2000.repository.ClaimRepository;
import com.assurcy2000.repository.ContractRepository;
import com.assurcy2000.repository.UserRepository;
import com.assurcy2000.security.Policy;
import com.assurcy2000.service.exceptions.NotFoundException;
import com.assurcy2000.service.exceptions.ValidationException;
import com.assurcy2000.util.AttachmentStorage;
import com.assurcy2000.util.Validation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.assurcy2000.security.Permission.*;

/**
 * Sinistres : déclaration par le client, consultation, traitement par l'agent
 * (statut, indemnisation, commentaires) et pièces justificatives.
 * <p>
 * Les droits sont vérifiés ici ({@code Policy}) : un client ne voit que ses sinistres ;
 * un sinistre qu'il ne peut pas lire est « introuvable » (404), pour ne pas révéler qu'il existe.
 * <p>
 * Transactions : {@code @Transactional} sur chaque méthode publique remplace {@code tx.inTransaction(...)}.
 * Spring ouvre la transaction avant la méthode et la valide après (ou l'annule si une exception
 * sort). Quand une méthode en appelle une autre de la même classe (ex. {@link #get} depuis
 * {@link #addComment}), elles partagent la même transaction, comme avec l'ancien {@code TransactionRunner}.
 */
@Service
public class ClaimService {

    /** Numéros de sinistre : SIN-<année>-<compteur sur 6 chiffres>, ex. SIN-2026-000001 (voir ReferenceNumbers). */
    static final String NUMBER_PREFIX = "SIN-";
    /** Largeur du compteur des numéros de sinistre. */
    static final int NUMBER_DIGITS = 6;

    private final ClaimRepository claims;
    private final ClaimHistoryRepository history;
    private final ClaimCommentRepository comments;
    private final ClaimAttachmentRepository attachments;
    private final ContractRepository contracts;
    private final UserRepository users;
    private final AttachmentStorage storage;

    /**
     * Spring appelle ce constructeur et lui passe les beans (injection par constructeur).
     */
    public ClaimService(ClaimRepository claims, ClaimHistoryRepository history, ClaimCommentRepository comments,
                        ClaimAttachmentRepository attachments, ContractRepository contracts, UserRepository users,
                        AttachmentStorage storage) {
        this.claims = claims;
        this.history = history;
        this.comments = comments;
        this.attachments = attachments;
        this.contracts = contracts;
        this.users = users;
        this.storage = storage;
    }

    /**
     * Sinistres visibles par l'utilisateur : tous pour l'agent et l'admin, les siens pour un client.
     *
     * @param actor utilisateur connecté
     * @return les sinistres, du plus récemment déclaré au plus ancien
     */
    @Transactional(readOnly = true)
    public List<Claim> listFor(SessionUser actor) {
        if (Policy.readsAll(actor, CLAIM_READ_ALL, CLAIM_READ_OWN)) return claims.findAllWithDetails();
        return claims.findByClient(actor.id());
    }

    /**
     * Liste de l'agent / l'admin : recherche par mot-clé (numéro du sinistre ou du contrat, prénom ou nom
     * du client, sans tenir compte de la casse), puis filtre par statut (null = tous).
     * Les compteurs par statut portent sur la recherche seule, pour les onglets.
     *
     * @param actor   agent ou administrateur connecté
     * @param keyword mot-clé ({@code null} ou vide : pas de recherche)
     * @param status  statut choisi dans les onglets ({@code null} : tous)
     * @return les sinistres affichés et les compteurs des onglets
     */
    @Transactional(readOnly = true)
    public ClaimSearchResult search(SessionUser actor, String keyword, ClaimStatus status) {
        String q = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<Claim> matches = listFor(actor).stream()
                .filter(c -> q.isEmpty() || matchesKeyword(c, q))
                .toList();

        Map<ClaimStatus, Long> counts = new EnumMap<>(ClaimStatus.class);
        for (ClaimStatus s : ClaimStatus.values()) counts.put(s, 0L);
        for (Claim c : matches) counts.merge(c.getStatus(), 1L, Long::sum);

        List<Claim> shown = status == null ? matches
                : matches.stream().filter(c -> c.getStatus() == status).toList();
        return new ClaimSearchResult(shown, status, matches.size(), counts);
    }

    /**
     * @return {@code true} si le numéro du sinistre ou du contrat, ou le nom du client contient le mot-clé
     */
    private static boolean matchesKeyword(Claim c, String q) {
        User client = c.getContract().getClient();
        return contains(c.getNumber(), q)
                || contains(c.getContract().getNumber(), q)
                || contains(client.getFirstName() + " " + client.getLastName(), q);
    }

    private static boolean contains(String value, String q) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(q);
    }

    /**
     * Un sinistre, si l'utilisateur a le droit de le lire.
     *
     * @param actor utilisateur connecté
     * @param id    identifiant du sinistre
     * @return le sinistre, avec son contrat, son client et son agent
     * @throws NotFoundException si le sinistre n'existe pas ou si l'utilisateur ne peut pas le lire
     */
    @Transactional(readOnly = true)
    public Claim get(SessionUser actor, Long id) {
        return claims.findWithDetailsById(id)
                .filter(c -> Policy.canRead(actor, CLAIM_READ_ALL, CLAIM_READ_OWN, c.getContract().getClient().getId()))
                .orElseThrow(() -> new NotFoundException("Sinistre introuvable."));
    }

    /**
     * Changements de statut d'un sinistre, du plus ancien au plus récent (mêmes droits de lecture que get).
     *
     * @param actor utilisateur connecté
     * @param id    identifiant du sinistre
     * @return l'historique des statuts
     * @throws NotFoundException si le sinistre n'existe pas ou si l'utilisateur ne peut pas le lire
     */
    @Transactional(readOnly = true)
    public List<ClaimHistory> history(SessionUser actor, Long id) {
        get(actor, id);
        return history.findByClaim(id);
    }

    /**
     * Commentaires internes d'un sinistre, du plus ancien au plus récent.
     * Notes de travail des agents : lisibles par l'agent et l'admin, jamais par le client.
     *
     * @param actor agent ou administrateur connecté
     * @param id    identifiant du sinistre
     * @return les commentaires, avec leur auteur
     * @throws com.assurcy2000.service.exceptions.ForbiddenException si l'utilisateur n'a pas le droit {@code CLAIM_READ_ALL}
     * @throws NotFoundException  si le sinistre n'existe pas
     */
    @Transactional(readOnly = true)
    public List<ClaimComment> comments(SessionUser actor, Long id) {
        Policy.require(actor, CLAIM_READ_ALL);
        get(actor, id);
        return comments.findByClaim(id);
    }

    /**
     * Ajoute un commentaire de l'agent connecté, quel que soit le statut du sinistre.
     *
     * @param actor agent connecté (auteur du commentaire)
     * @param id    identifiant du sinistre
     * @param text  texte du commentaire
     * @return le commentaire enregistré
     * @throws com.assurcy2000.service.exceptions.ForbiddenException si l'utilisateur n'a pas le droit {@code CLAIM_UPDATE}
     * @throws ValidationException si le commentaire est vide ou trop long
     */
    @Transactional
    public ClaimComment addComment(SessionUser actor, Long id, String text) {
        Policy.require(actor, CLAIM_UPDATE);
        Map<String, String> errors = new LinkedHashMap<>();
        String content = Validation.comment(text, errors); // déjà vérifié par le contrôleur : filet de sécurité
        if (!errors.isEmpty()) throw new ValidationException(errors);
        Claim claim = get(actor, id);
        return comments.save(new ClaimComment(content, claim, users.getReferenceById(actor.id())));
    }

    // ---------------------------------------------------------------- contrats proposés à la déclaration

    /**
     * Contrats actifs du client, proposés dans le formulaire de déclaration
     * (remplace l'appel à {@code ContractService.listOwnActive}).
     *
     * @param actor client connecté
     * @return ses contrats actifs, avec leur type d'assurance
     */
    @Transactional(readOnly = true)
    public List<Contract> declarableContracts(SessionUser actor) {
        Policy.require(actor, CLAIM_CREATE_OWN);
        return contracts.findByClientAndStatus(actor.id(), ContractStatus.ACTIF);
    }

    // ---------------------------------------------------------------- pièces justificatives

    /**
     * Pièces justificatives d'un sinistre (mêmes droits de lecture que get).
     *
     * @param actor   utilisateur connecté
     * @param claimId identifiant du sinistre
     * @return les pièces, dans l'ordre d'ajout
     * @throws NotFoundException si le sinistre n'existe pas ou si l'utilisateur ne peut pas le lire
     */
    @Transactional(readOnly = true)
    public List<ClaimAttachment> attachments(SessionUser actor, Long claimId) {
        get(actor, claimId);
        return attachments.findByClaim(claimId);
    }

    /**
     * Une pièce justificative, si l'utilisateur peut lire son sinistre ; sinon « introuvable ».
     *
     * @param actor        utilisateur connecté
     * @param attachmentId identifiant de la pièce
     * @return la pièce justificative
     * @throws NotFoundException si la pièce n'existe pas ou si l'utilisateur ne peut pas lire son sinistre
     */
    @Transactional(readOnly = true)
    public ClaimAttachment attachment(SessionUser actor, Long attachmentId) {
        ClaimAttachment attachment = attachments.findById(attachmentId)
                .orElseThrow(() -> new NotFoundException("Pièce justificative introuvable."));
        get(actor, attachment.getClaim().getId());
        return attachment;
    }

    /**
     * Emplacement du fichier d'une pièce justificative sur le disque.
     *
     * @param attachment pièce justificative
     * @return le chemin du fichier sur le disque
     */
    public Path fileOf(ClaimAttachment attachment) {
        return storage.resolve(attachment.getPath());
    }

    /**
     * Le client ajoute des pièces à l'un de ses sinistres, tant que le dossier n'est pas tranché
     * (DECLARE ou EN_ANALYSE), dans la limite de MAX_FILES pièces par sinistre.
     * <p>
     * Les fichiers sont copiés sur le disque puis enregistrés en base dans la même transaction ;
     * si elle est annulée, les fichiers déjà copiés sont supprimés (voir {@link #deleteIfRolledBack}).
     *
     * @param actor   client connecté
     * @param claimId identifiant du sinistre
     * @param files   fichiers envoyés
     * @return les pièces enregistrées
     * @throws ValidationException si aucun fichier n'est envoyé, si le dossier est déjà tranché, ou si les fichiers
     *                             ne respectent pas les règles (nombre total, taille, type)
     * @throws NotFoundException   si le sinistre n'existe pas ou n'appartient pas au client
     */
    @Transactional
    public List<ClaimAttachment> addAttachments(SessionUser actor, Long claimId, List<UploadedFile> files) {
        Policy.require(actor, CLAIM_CREATE_OWN);
        if (files.isEmpty()) {
            throw new ValidationException(Map.of("attachments", "Choisissez au moins un fichier."));
        }
        Claim claim = get(actor, claimId);
        if (!claim.getStatus().isUnderReview()) {
            throw new ValidationException(Map.of("attachments",
                    "Le dossier est traité : il n'est plus possible d'ajouter des pièces."));
        }
        Map<String, String> errors = new LinkedHashMap<>();
        // Mêmes règles que le contrôleur, mais avec le nombre de pièces déjà en base
        List<AttachmentStorage.Kind> kinds = Validation.attachments(files, attachments.countByClaimId(claimId), errors);
        if (!errors.isEmpty()) throw new ValidationException(errors);
        return saveAttachments(claim, files, kinds);
    }

    /**
     * Copie les fichiers sur le disque puis les enregistre en base, dans la transaction en cours.
     *
     * @param claim sinistre auquel joindre les pièces
     * @param files fichiers envoyés
     * @param kinds type réel de chaque fichier, détecté par la validation
     * @return les pièces enregistrées
     */
    private List<ClaimAttachment> saveAttachments(Claim claim, List<UploadedFile> files,
                                                  List<AttachmentStorage.Kind> kinds) {
        List<ClaimAttachment> saved = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            UploadedFile file = files.get(i);
            AttachmentStorage.Kind kind = kinds.get(i);
            String path = storage.store(claim.getId(), kind, file);
            deleteIfRolledBack(path);
            saved.add(attachments.save(new ClaimAttachment(
                    Validation.fileName(file.name()), path, kind.mimeType(), file.size(), claim)));
        }
        return saved;
    }

    /**
     * Si la transaction en cours est annulée (exception, échec de l'enregistrement…), supprime le fichier
     * déjà copié sur le disque : pas de fichier orphelin. Remplace la liste {@code stored} et le
     * {@code try/catch} autour de {@code tx.inTransaction} de la version JEE.
     *
     * @param path chemin relatif du fichier copié
     */
    private void deleteIfRolledBack(String path) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) storage.deleteQuietly(path);
            }
        });
    }

    // ---------------------------------------------------------------- déclaration

    /**
     * Déclare un sinistre sans pièce justificative.
     *
     * @param actor client connecté
     * @param req   déclaration, déjà vérifiée par le contrôleur
     * @return le sinistre créé (statut {@code DECLARE})
     * @throws ValidationException si la déclaration est invalide (voir {@link #declare(SessionUser, DeclareClaimRequest, List)})
     */
    @Transactional
    public Claim declare(SessionUser actor, DeclareClaimRequest req) {
        return declare(actor, req, List.of());
    }

    /**
     * Vérification du contrat et des fichiers + numéro + insertion du sinistre, de l'historique
     * et des pièces : une seule transaction. Si elle est annulée, les fichiers déjà copiés sont supprimés.
     * <p>
     * Revérifie les champs (filet de sécurité), puis vérifie le contrat : il doit appartenir au
     * client, être actif, et avoir commencé avant la date du sinistre.
     *
     * @param actor client connecté
     * @param req   déclaration, déjà vérifiée par le contrôleur
     * @param files pièces justificatives (peut être vide)
     * @return le sinistre créé (statut {@code DECLARE})
     * @throws com.assurcy2000.service.exceptions.ForbiddenException si l'utilisateur n'a pas le droit {@code CLAIM_CREATE_OWN}
     * @throws ValidationException si une règle n'est pas respectée (toutes les erreurs sont renvoyées ensemble)
     */
    @Transactional
    public Claim declare(SessionUser actor, DeclareClaimRequest req, List<UploadedFile> files) {
        Policy.require(actor, CLAIM_CREATE_OWN);
        Map<String, String> errors = new LinkedHashMap<>();

        // Champs obligatoires : déjà vérifiés et convertis par le contrôleur (filet de sécurité)
        if (req.contractId() == null) errors.put("contractId", "Choisissez un contrat.");
        if (req.claimDate() == null) errors.put("claimDate", "La date du sinistre est obligatoire.");
        else if (req.claimDate().isAfter(LocalDate.now())) {
            errors.put("claimDate", "La date du sinistre ne peut pas être dans le futur.");
        }
        if (req.type() == null) errors.put("type", "Type de sinistre invalide.");
        String description = Validation.claimDescription(req.description(), errors);
        if (req.estimatedAmount() == null || req.estimatedAmount().signum() <= 0) {
            errors.put("estimatedAmount", "Le montant estimé est obligatoire.");
        }

        // Règles qui demandent la base : contrat du client, actif, et sinistre pendant le contrat
        Contract contract = null;
        if (req.contractId() != null) {
            contract = contracts.findById(req.contractId()).orElse(null);
            if (contract == null || !contract.getClient().getId().equals(actor.id())) {
                errors.put("contractId", "Contrat introuvable.");
                contract = null;
            } else if (contract.getStatus() != ContractStatus.ACTIF) {
                errors.put("contractId", "Ce contrat n'est pas actif.");
            }
        }
        if (contract != null && !errors.containsKey("claimDate") && req.claimDate().isBefore(contract.getStartDate())) {
            errors.put("claimDate", "Le sinistre est antérieur au début du contrat.");
        }

        List<AttachmentStorage.Kind> kinds = Validation.attachments(files, 0, errors);

        if (!errors.isEmpty()) throw new ValidationException(errors);

        Claim claim = claims.save(new Claim(nextNumber(), req.claimDate(), description, req.type(),
                req.estimatedAmount(), contract));
        record(claim, null, ClaimStatus.DECLARE, actor);
        saveAttachments(claim, files, kinds);
        return claim;
    }

    /**
     * Change le statut d'un sinistre selon les transitions autorisées ({@link ClaimStatus#canMoveTo}).
     * <p>
     * L'agent connecté devient l'agent du dossier, et le changement est ajouté à l'historique.
     * Droit requis : {@code CLAIM_UPDATE}.
     *
     * @param actor agent connecté
     * @param id    identifiant du sinistre
     * @param next  nouveau statut
     * @return le sinistre modifié
     * @throws ValidationException si la transition n'est pas autorisée
     * @throws NotFoundException   si le sinistre n'existe pas
     */
    @Transactional
    public Claim changeStatus(SessionUser actor, Long id, ClaimStatus next) {
        Policy.require(actor, CLAIM_UPDATE);
        Claim claim = get(actor, id);
        if (!claim.getStatus().canMoveTo(next)) {
            throw new ValidationException(Map.of("status",
                    "Passage de " + claim.getStatus() + " à " + next + " impossible."));
        }
        ClaimStatus previous = claim.getStatus();
        claim.setStatus(next);
        claim.setAgent(users.getReferenceById(actor.id()));
        Claim updated = claims.save(claim);
        record(updated, previous, next, actor);
        return updated;
    }

    /**
     * Indemnise un sinistre accepté : il passe {@code INDEMNISE} avec le montant et la date du jour,
     * l'agent connecté devient l'agent du dossier et le changement est ajouté à l'historique.
     * Droit requis : {@code CLAIM_UPDATE}.
     * <p>
     * amount : déjà vérifié par le contrôleur (Validation.amount) ; revérifié ici en filet de sécurité.
     *
     * @param actor  agent connecté
     * @param id     identifiant du sinistre
     * @param amount montant de l'indemnisation
     * @return le sinistre indemnisé
     * @throws ValidationException si le montant est invalide ou si le sinistre n'est pas accepté
     * @throws NotFoundException   si le sinistre n'existe pas
     */
    @Transactional
    public Claim indemnify(SessionUser actor, Long id, BigDecimal amount) {
        Policy.require(actor, CLAIM_UPDATE);
        if (amount == null || amount.signum() <= 0 || amount.compareTo(Validation.CLAIM_AMOUNT_MAX) > 0) {
            throw new ValidationException(Map.of("amount", "Le montant de l'indemnisation n'est pas valide."));
        }
        Claim claim = get(actor, id);
        if (claim.getStatus() != ClaimStatus.ACCEPTE) {
            throw new ValidationException(Map.of("status", "Seul un sinistre accepté peut être indemnisé."));
        }
        claim.setIndemnifiedAmount(amount);
        claim.setIndemnificationDate(LocalDate.now());
        claim.setStatus(ClaimStatus.INDEMNISE);
        claim.setAgent(users.getReferenceById(actor.id()));
        Claim updated = claims.save(claim);
        record(updated, ClaimStatus.ACCEPTE, ClaimStatus.INDEMNISE, actor);
        return updated;
    }

    /**
     * Trace un changement de statut dans historique_sinistre, dans la transaction en cours.
     *
     * @param claim sinistre concerné
     * @param from  ancien statut ({@code null} à la déclaration)
     * @param to    nouveau statut
     * @param actor utilisateur qui fait le changement
     */
    private void record(Claim claim, ClaimStatus from, ClaimStatus to, SessionUser actor) {
        history.save(new ClaimHistory(claim, from, to, users.getReferenceById(actor.id())));
    }

    /**
     * @return le prochain numéro de sinistre de l'année en cours, ex. SIN-2026-000001
     */
    private String nextNumber() {
        return ReferenceNumbers.next(NUMBER_PREFIX, NUMBER_DIGITS, claims::findMaxNumberWithPrefix);
    }
}

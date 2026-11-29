package com.assurcy2000.controller.client;

import com.assurcy2000.controller.AttachmentDownload;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.DeclareClaimRequest;
import com.assurcy2000.dto.request.UploadedFile;
import com.assurcy2000.model.Claim;
import com.assurcy2000.model.ClaimAttachment;
import com.assurcy2000.model.enums.ClaimType;
import com.assurcy2000.security.UserSession;
import com.assurcy2000.service.ClaimService;
import com.assurcy2000.service.exceptions.ValidationException;
import com.assurcy2000.util.FormView;
import com.assurcy2000.util.Ids;
import com.assurcy2000.util.Strings;
import com.assurcy2000.util.Validation;
import com.assurcy2000.util.Views;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sinistres du client connecté (remplace {@code ClientClaimsServlet}). Mêmes URL qu'avant :
 * <ul>
 *   <li>{@code GET  /client/claims} : mes sinistres ;</li>
 *   <li>{@code GET  /client/claims?id=3} : détail d'un de mes sinistres (historique, pièces justificatives) ;</li>
 *   <li>{@code GET  /client/claims?new=1} : formulaire de déclaration ;</li>
 *   <li>{@code GET  /client/claims?attachment=7} : télécharger une de mes pièces justificatives ;</li>
 *   <li>{@code POST /client/claims} : déclarer un sinistre (multipart, champ fichiers {@code "attachments"}) ;</li>
 *   <li>{@code POST /client/claims} avec {@code action=attachments} et {@code id} : ajouter des pièces
 *       à un de mes sinistres.</li>
 * </ul>
 * Le choix entre les {@code GET} se fait avec {@code params = ...} : Spring appelle la méthode dont les
 * paramètres correspondent à l'URL ({@code "!new"} = le paramètre {@code new} est absent).
 * <p>
 * Les saisies sont vérifiées ici ({@link Validation}) avant l'appel au service ; {@link ClaimService}
 * vérifie ensuite ce qui demande la base (contrat du client et actif, date dans la période, nombre de
 * pièces déjà jointes).
 * <p>
 * Limites multipart (30 Mo) : {@code spring.servlet.multipart.*} dans {@code application.properties}.
 * La vraie règle (5 Mo par fichier, 5 fichiers) est vérifiée par {@code Validation.attachments}.
 */
@Controller
@RequestMapping("/client/claims")
public class ClientClaimController {

    /** Nom du champ de formulaire qui contient les fichiers joints. */
    private static final String FILES_FIELD = "attachments";

    private final ClaimService claimService;

    public ClientClaimController(ClaimService claimService) {
        this.claimService = claimService;
    }

    // ---------------------------------------------------------------- GET

    /** Liste des sinistres du client. */
    @GetMapping
    public String list(@AuthenticationPrincipal SessionUser me, Model model) {
        model.addAttribute("claims", claimService.listFor(me));
        return Views.CLIENT_CLAIMS;
    }

    /** Détail d'un sinistre : historique et pièces justificatives. */
    @GetMapping(params = {"id", "!new", "!attachment"})
    public String detail(@AuthenticationPrincipal SessionUser me, @RequestParam("id") String id, Model model) {
        return showDetail(me, Ids.required(id), model);
    }

    /** Formulaire de déclaration. */
    @GetMapping(params = {"new", "!attachment"})
    public String form(@AuthenticationPrincipal SessionUser me, Model model) {
        return showForm(me, model);
    }

    /** Téléchargement d'une pièce justificative du client. */
    @GetMapping(params = "attachment")
    public void download(@AuthenticationPrincipal SessionUser me, @RequestParam("attachment") String attachment,
                         HttpServletResponse response) throws IOException {
        ClaimAttachment file = claimService.attachment(me, Ids.required(attachment));
        AttachmentDownload.send(response, file, claimService.fileOf(file));
    }

    // ---------------------------------------------------------------- POST

    /**
     * Déclare un nouveau sinistre, ou ajoute des pièces si {@code action=attachments}.
     * <ol>
     *   <li>le contrôleur vérifie et convertit les saisies (contrat, date, type, description,
     *       montant estimé, fichiers) ;</li>
     *   <li>le service vérifie que le contrat appartient au client, qu'il est actif et que
     *       le sinistre a eu lieu pendant sa période, puis enregistre la déclaration ;</li>
     *   <li>en cas de succès, redirection vers le détail du sinistre créé.</li>
     * </ol>
     * En cas d'erreur, le formulaire est réaffiché en 400 avec les messages et la saisie ({@code param.*}).
     *
     * @param params champs du formulaire ({@code contractId}, {@code claimDate}, {@code type},
     *               {@code description}, {@code estimatedAmount}, ou {@code action} et {@code id})
     * @param parts  fichiers du champ {@code attachments} (absent si aucun fichier n'est choisi)
     */
    @PostMapping
    public String post(@AuthenticationPrincipal SessionUser me,
                       @RequestParam Map<String, String> params,
                       @RequestParam(name = FILES_FIELD, required = false) List<MultipartFile> parts,
                       Model model, HttpServletRequest request, HttpServletResponse response) {
        List<UploadedFile> files = files(parts);
        if ("attachments".equals(Strings.trimToEmpty(params.get("action")))) {
            return addAttachments(me, Ids.required(params.get("id")), files, model, request, response);
        }

        // 1. Vérification et conversion des saisies par le contrôleur
        Map<String, String> errors = new LinkedHashMap<>();
        DeclareClaimRequest form = new DeclareClaimRequest(
                Validation.requiredId(params.get("contractId"), "contractId", "Choisissez un contrat.", errors),
                Validation.claimDate(params.get("claimDate"), errors),
                Validation.claimType(params.get("type"), errors),
                Validation.claimDescription(params.get("description"), errors),
                Validation.amount(params.get("estimatedAmount"), "estimatedAmount", "Le montant estimé",
                        Validation.CLAIM_AMOUNT_MAX, true, errors));
        Validation.attachments(files, 0, errors);

        // 2. Le service vérifie le contrat (au client, actif) et que le sinistre est pendant le contrat
        if (errors.isEmpty()) {
            try {
                Claim claim = claimService.declare(me, form, files);
                UserSession.success(request, "Sinistre " + claim.getNumber() + " déclaré.");
                return "redirect:/client/claims?id=" + claim.getId();
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }
        reject(model, response, errors); // la saisie est réaffichée via param.* dans claim-form.jsp
        return showForm(me, model);
    }

    /**
     * Ajoute des pièces à un sinistre du client.
     * <ol>
     *   <li>le contrôleur vérifie les fichiers (nombre, taille, type réel) ;</li>
     *   <li>le service vérifie le statut du dossier et le total avec les pièces déjà jointes.</li>
     * </ol>
     */
    private String addAttachments(SessionUser me, Long id, List<UploadedFile> files, Model model,
                                  HttpServletRequest request, HttpServletResponse response) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (files.isEmpty()) errors.put("attachments", "Choisissez au moins un fichier.");
        else Validation.attachments(files, 0, errors);

        if (errors.isEmpty()) {
            try {
                int added = claimService.addAttachments(me, id, files).size();
                UserSession.success(request, added + (added > 1 ? " pièces ajoutées." : " pièce ajoutée."));
                return "redirect:/client/claims?id=" + id + "#attachments";
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }
        reject(model, response, errors);
        return showDetail(me, id, model);
    }

    // ---------------------------------------------------------------- vues

    private String showDetail(SessionUser me, Long id, Model model) {
        model.addAttribute("claim", claimService.get(me, id));
        model.addAttribute("history", claimService.history(me, id));
        model.addAttribute("attachments", claimService.attachments(me, id));
        return Views.CLIENT_CLAIM;
    }

    private String showForm(SessionUser me, Model model) {
        model.addAttribute("contracts", claimService.declarableContracts(me));
        model.addAttribute("claimTypes", ClaimType.values());
        return Views.CLIENT_CLAIM_FORM;
    }

    /** Erreurs lues par les JSP ({@code errors.champ}) et réponse en 400 (remplace {@code BaseServlet.rejectForm}). */
    private static void reject(Model model, HttpServletResponse response, Map<String, String> errors) {
        model.addAttribute(FormView.ERRORS, errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
    }

    /**
     * Fichiers réellement choisis (le navigateur envoie un champ vide si aucun fichier n'est choisi).
     * Convertis en {@link UploadedFile}, le format attendu par {@code Validation} et {@link ClaimService}.
     */
    private static List<UploadedFile> files(List<MultipartFile> parts) {
        List<UploadedFile> files = new ArrayList<>();
        if (parts == null) return files;
        for (MultipartFile part : parts) {
            String name = part.getOriginalFilename();
            if (name != null && !name.isBlank()) {
                files.add(new UploadedFile(name, part.getSize(), part::getInputStream));
            }
        }
        return files;
    }
}

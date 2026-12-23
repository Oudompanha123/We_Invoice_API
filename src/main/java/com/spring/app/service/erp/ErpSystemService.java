package com.spring.app.service.erp;

import com.spring.app.service.webhook.WebhookUrlPolicy;

import com.spring.app.common.Pagination;
import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.domain.erp.ErpSystemRepository;
import com.spring.app.domain.role.Role;
import com.spring.app.domain.role.RoleRepository;
import com.spring.app.domain.user.User;
import com.spring.app.domain.user.UserRepository;
import com.spring.app.enums.RoleName;
import com.spring.app.enums.Status;
import com.spring.app.exception.BusinessException;
import com.spring.app.helper.CurrentUser;
import com.spring.app.payload.erp.*;
import com.spring.app.util.PageParams;
import com.spring.app.util.SecretGenerator;
import com.spring.app.util.SortUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * ERP systems for the Settings > ERP Integration screen.
 * SYS_ADMIN sees and manages all of them. A company login (USER) sees only its own,
 * may change only the API endpoint, and may generate its own API key.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ErpSystemService {

    /** UI column id -> entity property (components/ui/settings/erp-integration/columns.tsx) */
    private static final Map<String, String> SORTABLE = Map.of(
            "systemName", "systemName",
            "companyName", "companyName",
            "vatin", "vatTin",
            "regDtm", "createdAt",
            "callbackUrl", "apiEndpoint",
            "clientId", "clientId"
    );
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ErpSystemRepository erpSystemRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final com.spring.app.service.webhook.WebhookUrlPolicy webhookUrlPolicy;

    @Transactional(readOnly = true)
    public ErpSystemListResponse list(CurrentUser me, String systemName, String search,
                                      Integer pageNumber, Integer pageSize, String sortColumns) {
        Sort sort = SortUtils.parse(sortColumns, SORTABLE, DEFAULT_SORT);
        PageRequest pageable = PageRequest.of(PageParams.pageNumber(pageNumber), PageParams.pageSize(pageSize), sort);

        Specification<ErpSystem> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("status"), Status.ACTIVE));
            if (!me.sysAdmin()) {
                p.add(cb.equal(root.get("owner").get("userId"), me.userId()));
            }
            if (StringUtils.hasText(systemName)) {
                p.add(cb.equal(cb.lower(root.get("systemName")), systemName.trim().toLowerCase()));
            }
            if (StringUtils.hasText(search)) {
                String like = PageParams.likePattern(search);
                p.add(cb.or(
                        cb.like(cb.lower(root.get("systemName")), like, '\\'),
                        cb.like(cb.lower(root.get("companyName")), like, '\\'),
                        cb.like(cb.lower(root.get("vatTin")), like, '\\')
                ));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };

        Page<ErpSystem> page = erpSystemRepository.findAll(spec, pageable);
        return new ErpSystemListResponse(new Pagination(page), page.map(this::toResponse).getContent());
    }

    @Transactional(readOnly = true)
    public List<SystemNameResponse> systemNames(CurrentUser me) {
        List<ErpSystem> systems = me.sysAdmin()
                ? erpSystemRepository.findAllActive()
                : erpSystemRepository.findAllActiveByOwner(me.userId());
        return systems.stream().map(e -> new SystemNameResponse(e.getId(), e.getSystemName())).toList();
    }

    /** Registers an ERP system and creates the company's web login. SYS_ADMIN only. */
    @Transactional
    public ErpSystemResponse create(CurrentUser me, ErpSystemCreateRequest request) {
        me.requireSysAdmin();

        String vatTin = request.vatTin().trim();
        String systemName = request.systemName().trim();
        String username = request.userId().trim();

        if (erpSystemRepository.existsByVatTinAndSystemNameIgnoreCaseAndStatus(vatTin, systemName, Status.ACTIVE)) {
            throw BusinessException.alreadyExists("ERP system", "system name", systemName);
        }
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw BusinessException.alreadyExists("User", "user ID", username);
        }

        Role userRole = roleRepository.findByRoleName(RoleName.USER)
                .orElseThrow(() -> new IllegalStateException("Role USER is missing"));

        User owner = new User();
        owner.setUsername(username);
        owner.setPassword(passwordEncoder.encode(request.password()));
        owner.setCompanyName(request.companyName().trim());
        owner.setStatus(Status.ACTIVE);
        owner.setEmailVerified(false);
        owner.setRoles(new HashSet<>(Set.of(userRole)));
        userRepository.save(owner);

        ErpSystem erp = ErpSystem.builder()
                .systemName(systemName)
                .companyName(request.companyName().trim())
                .vatTin(vatTin)
                .apiEndpoint(webhookUrl(request.apiEndpoint()))
                .apiKey(SecretGenerator.token(32))
                .owner(owner)
                .status(Status.ACTIVE)
                .build();
        erpSystemRepository.save(erp);

        log.info("ERP system {} registered for login '{}' by user {}", erp.getId(), username, me.userId());
        return toResponse(erp);
    }

    @Transactional
    public ErpSystemResponse update(CurrentUser me, Long id, ErpSystemUpdateRequest request) {
        ErpSystem erp = loadVisible(me, id);

        if (!me.sysAdmin()) {
            // The UI shows these fields read-only for company logins but still sends them back unchanged
            if (changed(request.companyName(), erp.getCompanyName())
                    || changed(request.vatTin(), erp.getVatTin())
                    || changed(request.systemName(), erp.getSystemName())) {
                throw BusinessException.forbidden("Only a system administrator can change the company name, VAT TIN or system name");
            }
        } else {
            String vatTin = request.vatTin() != null ? request.vatTin().trim() : erp.getVatTin();
            String systemName = request.systemName() != null ? request.systemName().trim() : erp.getSystemName();
            if (erpSystemRepository.existsByVatTinAndSystemNameIgnoreCaseAndStatusAndIdNot(vatTin, systemName, Status.ACTIVE, id)) {
                throw BusinessException.alreadyExists("ERP system", "system name", systemName);
            }
            if (request.companyName() != null) erp.setCompanyName(request.companyName().trim());
            erp.setVatTin(vatTin);
            erp.setSystemName(systemName);
        }

        if (request.apiEndpoint() != null) {
            erp.setApiEndpoint(webhookUrl(request.apiEndpoint()));
        }
        // The company's own payment details for generated KHQR codes
        if (request.bakongAccountId() != null) erp.setBakongAccountId(blankToNull(request.bakongAccountId()));
        if (request.khqrMerchantId() != null) erp.setKhqrMerchantId(blankToNull(request.khqrMerchantId()));
        if (request.khqrAcquiringBank() != null) erp.setKhqrAcquiringBank(blankToNull(request.khqrAcquiringBank()));
        if (request.khqrCity() != null) erp.setKhqrCity(blankToNull(request.khqrCity()));
        return toResponse(erp);
    }

    /** Soft delete. Invoices are kept; the ERP's credentials stop working. SYS_ADMIN only. */
    @Transactional
    public void delete(CurrentUser me, Long id) {
        me.requireSysAdmin();
        ErpSystem erp = loadVisible(me, id);
        erp.setStatus(Status.DELETED);
        erp.setClientId(null);
        erp.setClientSecretHash(null);
        erp.setClientSecretMasked(null);
        log.info("ERP system {} deleted by user {}", id, me.userId());
    }

    /**
     * Issues a new client secret (and a client id the first time).
     * The previous secret stops working. The plain secret is returned only here.
     */
    @Transactional
    public ApiKeyResponse generateApiKey(CurrentUser me, Long id) {
        ErpSystem erp = loadVisible(me, id);
        if (erp.getClientId() == null) {
            String clientId;
            do {
                clientId = "erp_" + SecretGenerator.hex(12);
            } while (erpSystemRepository.existsByClientId(clientId));
            erp.setClientId(clientId);
        }
        String secret = SecretGenerator.token(32);
        erp.setClientSecretHash(passwordEncoder.encode(secret));
        erp.setClientSecretMasked(SecretGenerator.mask(secret));
        log.info("API key generated for ERP system {} by user {}", id, me.userId());
        return new ApiKeyResponse(erp.getClientId(), secret);
    }

    /**
     * Issues a new API key, the secret webhooks are signed with. The previous one stops matching at once,
     * so the ERP must be given the new key.
     */
    @Transactional
    public ErpSystemResponse regenerateSigningKey(CurrentUser me, Long id) {
        ErpSystem erp = loadVisible(me, id);
        erp.setApiKey(SecretGenerator.token(32));
        log.info("Webhook signing key (API key) regenerated for ERP system {} by user {}", id, me.userId());
        return toResponse(erp);
    }

    /** An active ERP system the user may see: their own, or any for SYS_ADMIN. */
    @Transactional(readOnly = true)
    public ErpSystem findVisible(CurrentUser me, Long id) {
        ErpSystem erp = loadVisible(me, id);
        erp.getOwner().getUserId(); // initialise for use after the transaction
        return erp;
    }

    /** "erp.example.com/hook" -> "https://erp.example.com/hook", after checking it may be called. */
    private String webhookUrl(String value) {
        String url = WebhookUrlPolicy.normalize(value);
        if (url == null) return null;
        String refused = webhookUrlPolicy.checkSyntax(url);
        if (refused != null) {
            throw new BusinessException(refused, "INVALID_PARAMETER");
        }
        return url;
    }

    private ErpSystem loadVisible(CurrentUser me, Long id) {
        ErpSystem erp = erpSystemRepository.findByIdAndStatus(id, Status.ACTIVE)
                .orElseThrow(() -> BusinessException.notFound("ERP system", id));
        if (!me.sysAdmin() && !erp.getOwner().getUserId().equals(me.userId())) {
            // Same answer as a missing id, so ids of other companies are not revealed
            throw BusinessException.notFound("ERP system", id);
        }
        return erp;
    }

    private static boolean changed(String requested, String current) {
        return requested != null && !Objects.equals(requested.trim(), current);
    }

    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private ErpSystemResponse toResponse(ErpSystem e) {
        return new ErpSystemResponse(
                e.getId(),
                e.getSystemName(),
                e.getCompanyName(),
                e.getVatTin(),
                e.getApiKey(),
                e.getApiEndpoint(),
                e.getClientId(),
                e.getClientSecretMasked(),
                e.getStatus().name(),
                e.getCreatedAt() == null ? null : e.getCreatedAt().toString(),
                e.getBakongAccountId(),
                e.getKhqrMerchantId(),
                e.getKhqrAcquiringBank(),
                e.getKhqrCity()
        );
    }
}

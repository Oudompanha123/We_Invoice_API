package com.spring.app.service.invoice;

import com.spring.app.common.Pagination;
import com.spring.app.domain.erp.ErpSystem;
import com.spring.app.domain.invoice.Invoice;
import com.spring.app.domain.invoice.InvoiceRepository;
import com.spring.app.exception.BusinessException;
import com.spring.app.helper.CurrentUser;
import com.spring.app.payload.invoice.InvoiceListResponse;
import com.spring.app.payload.invoice.InvoiceResponse;
import com.spring.app.service.client.ClientDocumentService;
import com.spring.app.service.pdf.InvoicePdfRenderer;
import com.spring.app.util.PageParams;
import com.spring.app.util.SortUtils;
import jakarta.persistence.criteria.Fetch;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.Map;

/** Invoice list for the Invoices screen. A company login sees only invoices of its own ERP systems. */
@Service
@RequiredArgsConstructor
public class InvoiceService {

    /** UI column id -> entity property (components/ui/invoices/columns.tsx) */
    private static final Map<String, String> SORTABLE = Map.ofEntries(
            Map.entry("invoiceDate", "invoiceDate"),
            Map.entry("erpSystem", "erpSystem.systemName"),
            Map.entry("sellerNameEn", "sellerName"),
            Map.entry("sellerVatin", "sellerTaxId"),
            Map.entry("customerNameEn", "customerName"),
            Map.entry("customerVatin", "customerTaxId"),
            Map.entry("documentNumber", "invoiceNo"),
            Map.entry("documentId", "einvoiceId"),
            Map.entry("grandTotal", "amount"),
            Map.entry("totalVatAmount", "vatAmount"),
            Map.entry("currencyCode", "currencyCode"),
            Map.entry("invoiceStatus", "status"),
            Map.entry("issueDateTime", "issueDateTime"),
            Map.entry("dueDateTime", "dueDateTime"),
            Map.entry("paymentTerms", "note")
    );
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("invoiceDate"), Sort.Order.desc("id"));
    private static final int MAX_RANGE_DAYS = 366;

    /** The All / Inbox / Sent tabs, seen from the company that owns the ERP system. */
    enum Direction {
        ALL, INBOX, SENT;

        static Direction parse(String value) {
            if (!StringUtils.hasText(value)) return ALL;
            try {
                return valueOf(value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new BusinessException("direction must be all, inbox or sent", "INVALID_PARAMETER");
            }
        }
    }

    private final InvoiceRepository invoiceRepository;
    private final InvoicePdfRenderer pdfRenderer;

    /** The tax invoice PDF. A company login sees only its own invoices; others look missing. */
    @Transactional(readOnly = true)
    public ClientDocumentService.Pdf pdf(CurrentUser me, Long id) {
        Invoice invoice = (me.sysAdmin()
                ? invoiceRepository.findById(id)
                : invoiceRepository.findByIdAndErpSystemOwnerUserId(id, me.userId()))
                .orElseThrow(() -> BusinessException.notFound("Invoice", id));
        return new ClientDocumentService.Pdf(InvoicePdfRenderer.fileName(invoice), pdfRenderer.render(invoice));
    }

    @Transactional(readOnly = true)
    public InvoiceListResponse list(CurrentUser me, String startDate, String endDate, String erpSystem,
                                    Integer pageNumber, Integer pageSize, String search, String sortColumns,
                                    String directionParam) {
        Direction direction = Direction.parse(directionParam);
        LocalDate start = PageParams.date(startDate, "start_date");
        LocalDate end = PageParams.date(endDate, "end_date");
        if (start != null && end != null) {
            if (start.isAfter(end)) {
                throw new BusinessException("start_date must not be after end_date", "INVALID_PARAMETER");
            }
            if (start.plusDays(MAX_RANGE_DAYS).isBefore(end)) {
                throw new BusinessException("The date range must not exceed one year", "INVALID_PARAMETER");
            }
        }
        Long erpSystemId = PageParams.optionalId(erpSystem, "erp_system");

        Sort sort = SortUtils.parse(sortColumns, SORTABLE, DEFAULT_SORT);
        PageRequest pageable = PageRequest.of(PageParams.pageNumber(pageNumber), PageParams.pageSize(pageSize), sort);

        // Same filters for the page and for each tab's count; only the direction differs
        Function<Direction, Specification<Invoice>> specFor = dir -> (root, query, cb) -> {
            Join<Invoice, ErpSystem> erp;
            // Fetch the ERP system with the page (the count query cannot fetch)
            if (query != null && Long.class != query.getResultType() && long.class != query.getResultType()) {
                Fetch<Invoice, ErpSystem> fetch = root.fetch("erpSystem", JoinType.INNER);
                @SuppressWarnings("unchecked")
                Join<Invoice, ErpSystem> fetchJoin = (Join<Invoice, ErpSystem>) fetch;
                erp = fetchJoin;
            } else {
                erp = root.join("erpSystem", JoinType.INNER);
            }

            List<Predicate> p = new ArrayList<>();
            if (!me.sysAdmin()) {
                p.add(cb.equal(erp.get("owner").get("userId"), me.userId()));
            }
            if (start != null) p.add(cb.greaterThanOrEqualTo(root.get("invoiceDate"), start));
            if (end != null) p.add(cb.lessThanOrEqualTo(root.get("invoiceDate"), end));
            if (erpSystemId != null) p.add(cb.equal(erp.get("id"), erpSystemId));
            if (StringUtils.hasText(search)) {
                String like = PageParams.likePattern(search);
                p.add(cb.or(
                        cb.like(cb.lower(root.get("invoiceNo")), like, '\\'),
                        cb.like(cb.lower(root.get("einvoiceId")), like, '\\'),
                        cb.like(cb.lower(root.get("customerName")), like, '\\'),
                        cb.like(cb.lower(root.get("customerTaxId")), like, '\\'),
                        cb.like(cb.lower(root.get("sellerName")), like, '\\'),
                        cb.like(cb.lower(root.get("sellerTaxId")), like, '\\'),
                        // Product ID column
                        cb.like(cb.lower(erp.get("systemName")), like, '\\')
                ));
            }
            // Sent: the company is the seller; Inbox: it is the customer
            if (dir == Direction.SENT) p.add(cb.equal(root.get("sellerTaxId"), erp.get("vatTin")));
            if (dir == Direction.INBOX) p.add(cb.equal(root.get("customerTaxId"), erp.get("vatTin")));
            return cb.and(p.toArray(Predicate[]::new));
        };

        Page<Invoice> page = invoiceRepository.findAll(specFor.apply(direction), pageable);
        InvoiceListResponse.Counts counts = new InvoiceListResponse.Counts(
                direction == Direction.ALL ? page.getTotalElements() : invoiceRepository.count(specFor.apply(Direction.ALL)),
                direction == Direction.INBOX ? page.getTotalElements() : invoiceRepository.count(specFor.apply(Direction.INBOX)),
                direction == Direction.SENT ? page.getTotalElements() : invoiceRepository.count(specFor.apply(Direction.SENT)));
        return new InvoiceListResponse(new Pagination(page), page.map(InvoiceService::toResponse).getContent(), counts);
    }

    private static InvoiceResponse toResponse(Invoice i) {
        return new InvoiceResponse(
                i.getId(),
                i.getInvoiceDate(),
                i.getErpSystem().getSystemName(),
                i.getCustomerName(),
                i.getCustomerTaxId(),
                i.getSellerName(),
                i.getSellerTaxId(),
                i.getInvoiceNo(),
                i.getEinvoiceId(),
                i.getAmount(),
                i.getStatus().name(),
                i.getCurrencyCode(),
                i.getVatAmount(),
                i.getIssueDateTime(),
                i.getDueDateTime(),
                i.getNote()
        );
    }
}

package com.spring.app.service.client;

import com.spring.app.common.PaginatedResponse;
import com.spring.app.domain.client.ClientConnection;
import com.spring.app.domain.invoice.Invoice;
import com.spring.app.domain.invoice.InvoiceRepository;
import com.spring.app.exception.BusinessException;
import com.spring.app.payload.client.DocumentItem;
import com.spring.app.service.pdf.InvoicePdfRenderer;
import com.spring.app.util.PageParams;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Invoices of a connected company, for client apps. */
@Service
@RequiredArgsConstructor
public class ClientDocumentService {

    private final ClientConnectService connectService;
    private final InvoiceRepository invoiceRepository;
    private final InvoicePdfRenderer pdfRenderer;

    @Transactional(readOnly = true)
    public PaginatedResponse<DocumentItem> list(Jwt token, String memberId, Integer page, Integer size) {
        ClientConnection connection = connectService.activeConnection(token, memberId);
        PageRequest pageable = PageRequest.of(PageParams.pageNumber(page), PageParams.pageSize(size),
                Sort.by(Sort.Order.desc("invoiceDate"), Sort.Order.desc("id")));
        Page<DocumentItem> result = invoiceRepository
                .findByErpSystemOwnerUserId(connection.getUser().getUserId(), pageable)
                .map(ClientDocumentService::toItem);
        return PaginatedResponse.from(result);
    }

    public record Pdf(String fileName, byte[] content) {
    }

    @Transactional(readOnly = true)
    public Pdf download(Jwt token, String memberId, String documentId) {
        ClientConnection connection = connectService.activeConnection(token, memberId);
        Long id;
        try {
            id = Long.valueOf(documentId);
        } catch (NumberFormatException e) {
            throw BusinessException.notFound("Document", documentId);
        }
        // Another company's invoice looks the same as a missing one
        Invoice invoice = invoiceRepository.findByIdAndErpSystemOwnerUserId(id, connection.getUser().getUserId())
                .orElseThrow(() -> BusinessException.notFound("Document", documentId));
        String fileName = "invoice-" + invoice.getInvoiceNo().replaceAll("[^A-Za-z0-9._-]", "_") + ".pdf";
        return new Pdf(fileName, pdfRenderer.render(invoice));
    }

    private static DocumentItem toItem(Invoice i) {
        return new DocumentItem(
                String.valueOf(i.getId()),
                i.getInvoiceNo(),
                i.getInvoiceDate(),
                i.getAmount(),
                i.getVatAmount(),
                i.getCurrencyCode(),
                i.getStatus().name(),
                i.getEinvoiceId(),
                i.getCustomerName(),
                i.getCustomerTaxId(),
                i.getSellerName(),
                i.getSellerTaxId());
    }
}

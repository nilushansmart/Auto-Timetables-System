package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.platform.*;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ConflictException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.SubscriptionExpiredException;
import me.nilushan.timetables_be.model.entity.Invoice;
import me.nilushan.timetables_be.model.entity.School;
import me.nilushan.timetables_be.model.entity.SchoolSubscription;
import me.nilushan.timetables_be.model.entity.SubscriptionPlan;
import me.nilushan.timetables_be.model.enums.BillingCycle;
import me.nilushan.timetables_be.model.enums.InvoiceStatus;
import me.nilushan.timetables_be.model.enums.SubscriptionStatus;
import me.nilushan.timetables_be.repository.InvoiceRepository;
import me.nilushan.timetables_be.repository.SchoolRepository;
import me.nilushan.timetables_be.repository.SchoolSubscriptionRepository;
import me.nilushan.timetables_be.repository.SubscriptionPlanRepository;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.SubscriptionService;
import me.nilushan.timetables_be.service.billing.PaymentProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SubscriptionServiceImpl implements SubscriptionService {

    private final SubscriptionPlanRepository planRepository;
    private final SchoolSubscriptionRepository subscriptionRepository;
    private final InvoiceRepository invoiceRepository;
    private final SchoolRepository schoolRepository;
    private final PaymentProvider paymentProvider;
    private final AuditLogService auditLogService;

    @Override
    @Transactional(readOnly = true)
    public List<SubscriptionPlanResponse> listPlans() {
        return planRepository.findByActiveTrueOrderByPriceLkrAsc().stream()
                .map(p -> new SubscriptionPlanResponse(
                        p.getId(), p.getCode(), p.getName(), p.getDescription(),
                        p.getPriceLkr(), p.getBillingCycle(), p.getMaxTeachers(), p.getMaxClasses(), p.getActive()
                ))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public SchoolSubscriptionResponse getSchoolSubscription(Long schoolId) {
        ensureSchoolExists(schoolId);
        SchoolSubscription sub = subscriptionRepository.findFirstBySchoolIdOrderByExpiresAtDesc(schoolId)
                .orElseThrow(() -> new ResourceNotFoundException("No subscription found for school " + schoolId));
        return toResponse(sub);
    }

    @Override
    @Transactional
    public SchoolSubscriptionResponse assignSubscription(Long schoolId, AssignSubscriptionRequest request) {
        ensureSchoolExists(schoolId);
        SubscriptionPlan plan = planRepository.findByCode(request.planCode().trim().toUpperCase())
                .orElseThrow(() -> new ResourceNotFoundException("SubscriptionPlan code=" + request.planCode()));

        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime defaultExpiry = plan.getBillingCycle() == BillingCycle.ANNUAL
                ? now.plusYears(1)
                : now.plusDays(30);

        SchoolSubscription sub = subscriptionRepository.findFirstBySchoolIdOrderByExpiresAtDesc(schoolId)
                .orElseGet(() -> SchoolSubscription.builder()
                        .schoolId(schoolId)
                        .startsAt(now)
                        .build());

        SubscriptionStatus nextStatus = request.status() != null
                ? request.status()
                : ("FREE_TRIAL".equals(plan.getCode()) ? SubscriptionStatus.TRIAL : SubscriptionStatus.ACTIVE);

        sub.setPlanId(plan.getId());
        sub.setStatus(nextStatus);
        sub.setExpiresAt(request.expiresAt() != null ? request.expiresAt() : defaultExpiry);
        sub.setAutoRenew(Boolean.TRUE.equals(request.autoRenew()));
        sub.setUpdatedAt(now);

        SchoolSubscription saved = subscriptionRepository.save(sub);
        auditLogService.logCurrent("SUBSCRIPTION_UPDATED", "school_subscription", saved.getId(), Map.of(
                "targetSchoolId", schoolId,
                "planCode", plan.getCode(),
                "status", saved.getStatus().name(),
                "expiresAt", saved.getExpiresAt().toString()
        ));
        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public void assertGenerationAllowed(Long schoolId) {
        School school = schoolRepository.findById(schoolId)
                .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));
        if (!Boolean.TRUE.equals(school.getActive()) || school.getDeletedAt() != null) {
            throw new SubscriptionExpiredException(
                    "School account is deactivated or scheduled for deletion. Timetable generation is disabled.");
        }

        SchoolSubscription sub = subscriptionRepository.findFirstBySchoolIdOrderByExpiresAtDesc(schoolId)
                .orElseThrow(() -> new SubscriptionExpiredException(
                        "No active subscription plan found for this school. Contact platform administration or settle your invoice to generate timetables."));

        OffsetDateTime now = OffsetDateTime.now();
        boolean expiredByStatus = sub.getStatus() == SubscriptionStatus.EXPIRED
                || sub.getStatus() == SubscriptionStatus.CANCELLED;
        boolean expiredByTime = sub.getExpiresAt() != null && !sub.getExpiresAt().isAfter(now);

        if (expiredByStatus || expiredByTime) {
            String expiryLabel = sub.getExpiresAt() != null ? sub.getExpiresAt().toLocalDate().toString() : "N/A";
            throw new SubscriptionExpiredException(
                    "School subscription expired on " + expiryLabel
                            + ". Existing timetables remain viewable; please renew or mark your invoice paid to generate new timetables.");
        }
    }

    @Override
    @Transactional
    public InvoiceResponse generateInvoice(Long schoolId, GenerateInvoiceRequest request) {
        ensureSchoolExists(schoolId);
        if (request.periodEnd().isBefore(request.periodStart())) {
            throw new BadRequestException("periodEnd cannot be before periodStart");
        }

        SchoolSubscription sub = subscriptionRepository.findFirstBySchoolIdOrderByExpiresAtDesc(schoolId).orElse(null);
        SubscriptionPlan plan = resolvePlan(request.planCode(), sub);

        BigDecimal amount = request.amountLkr() != null ? request.amountLkr() : plan.getPriceLkr();
        if (amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("amountLkr cannot be negative");
        }

        LocalDate dueDate = request.dueDate() != null ? request.dueDate() : LocalDate.now().plusDays(14);
        String invoiceNo = "INV-" + schoolId + "-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
                + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String providerRef = paymentProvider.createChargeIntent(schoolId, invoiceNo, amount, dueDate);

        Invoice invoice = invoiceRepository.save(Invoice.builder()
                .schoolId(schoolId)
                .subscriptionId(sub != null ? sub.getId() : null)
                .invoiceNo(invoiceNo)
                .periodStart(request.periodStart())
                .periodEnd(request.periodEnd())
                .amountLkr(amount)
                .status(InvoiceStatus.PENDING)
                .provider(paymentProvider.getProviderCode())
                .providerReference(providerRef)
                .dueDate(dueDate)
                .notes(request.notes())
                .build());

        auditLogService.logCurrent("INVOICE_GENERATED", "invoice", invoice.getId(), Map.of(
                "targetSchoolId", schoolId,
                "invoiceNo", invoice.getInvoiceNo(),
                "amountLkr", invoice.getAmountLkr(),
                "provider", invoice.getProvider()
        ));
        return toInvoiceResponse(invoice);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<InvoiceResponse> listInvoices(Long schoolId, Pageable pageable) {
        ensureSchoolExists(schoolId);
        return invoiceRepository.findBySchoolIdOrderByCreatedAtDesc(schoolId, pageable)
                .map(this::toInvoiceResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<InvoiceResponse> listAllInvoices(Long schoolId, InvoiceStatus status, Pageable pageable) {
        Page<Invoice> page;
        if (schoolId != null && status != null) {
            page = invoiceRepository.findBySchoolIdAndStatusOrderByCreatedAtDesc(schoolId, status, pageable);
        } else if (schoolId != null) {
            page = invoiceRepository.findBySchoolIdOrderByCreatedAtDesc(schoolId, pageable);
        } else if (status != null) {
            page = invoiceRepository.findByStatusOrderByCreatedAtDesc(status, pageable);
        } else {
            page = invoiceRepository.findAllByOrderByCreatedAtDesc(pageable);
        }
        return page.map(this::toInvoiceResponse);
    }

    @Override
    @Transactional
    public InvoiceResponse markInvoicePaid(Long invoiceId, MarkInvoicePaidRequest request) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", invoiceId));
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new ConflictException("Invoice " + invoice.getInvoiceNo() + " is already marked PAID");
        }
        if (invoice.getStatus() == InvoiceStatus.VOID) {
            throw new ConflictException("Cannot mark VOID invoice " + invoice.getInvoiceNo() + " as PAID");
        }

        String externalRef = request != null ? request.providerReference() : null;
        String confirmedRef = paymentProvider.confirmManualSettlement(invoice.getInvoiceNo(), externalRef);
        OffsetDateTime now = OffsetDateTime.now();

        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaidAt(now);
        invoice.setProviderReference(confirmedRef);
        if (request != null && request.notes() != null && !request.notes().isBlank()) {
            invoice.setNotes(request.notes());
        }
        Invoice saved = invoiceRepository.save(invoice);

        // Renew / reactivate school subscription when paid
        int months = (request != null && request.extendMonths() != null && request.extendMonths() > 0)
                ? request.extendMonths()
                : 1;
        subscriptionRepository.findFirstBySchoolIdOrderByExpiresAtDesc(invoice.getSchoolId()).ifPresent(sub -> {
            OffsetDateTime base = (sub.getExpiresAt() != null && sub.getExpiresAt().isAfter(now))
                    ? sub.getExpiresAt()
                    : now;
            sub.setStatus(SubscriptionStatus.ACTIVE);
            sub.setExpiresAt(base.plusMonths(months));
            sub.setUpdatedAt(now);
            subscriptionRepository.save(sub);
        });

        auditLogService.logCurrent("INVOICE_MARKED_PAID", "invoice", saved.getId(), Map.of(
                "targetSchoolId", saved.getSchoolId(),
                "invoiceNo", saved.getInvoiceNo(),
                "providerReference", confirmedRef
        ));
        return toInvoiceResponse(saved);
    }

    private SubscriptionPlan resolvePlan(String planCode, SchoolSubscription sub) {
        if (planCode != null && !planCode.isBlank()) {
            return planRepository.findByCode(planCode.trim().toUpperCase())
                    .orElseThrow(() -> new ResourceNotFoundException("SubscriptionPlan code=" + planCode));
        }
        if (sub != null) {
            return planRepository.findById(sub.getPlanId())
                    .orElseThrow(() -> new ResourceNotFoundException("SubscriptionPlan", sub.getPlanId()));
        }
        return planRepository.findByCode("STANDARD")
                .orElseThrow(() -> new ResourceNotFoundException("Default SubscriptionPlan STANDARD not found"));
    }

    private void ensureSchoolExists(Long schoolId) {
        School school = schoolRepository.findById(schoolId)
                .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));
        if (school.getDeletedAt() != null) {
            throw new ResourceNotFoundException("School", schoolId);
        }
    }

    private SchoolSubscriptionResponse toResponse(SchoolSubscription sub) {
        SubscriptionPlan plan = planRepository.findById(sub.getPlanId()).orElse(null);
        boolean expired = sub.getStatus() == SubscriptionStatus.EXPIRED
                || sub.getStatus() == SubscriptionStatus.CANCELLED
                || (sub.getExpiresAt() != null && !sub.getExpiresAt().isAfter(OffsetDateTime.now()));
        return new SchoolSubscriptionResponse(
                sub.getId(),
                sub.getSchoolId(),
                sub.getPlanId(),
                plan != null ? plan.getCode() : null,
                plan != null ? plan.getName() : null,
                sub.getStatus(),
                sub.getStartsAt(),
                sub.getExpiresAt(),
                sub.getAutoRenew(),
                expired
        );
    }

    private InvoiceResponse toInvoiceResponse(Invoice inv) {
        return new InvoiceResponse(
                inv.getId(),
                inv.getSchoolId(),
                inv.getSubscriptionId(),
                inv.getInvoiceNo(),
                inv.getPeriodStart(),
                inv.getPeriodEnd(),
                inv.getAmountLkr(),
                inv.getStatus(),
                inv.getProvider(),
                inv.getProviderReference(),
                inv.getDueDate(),
                inv.getPaidAt(),
                inv.getNotes(),
                inv.getCreatedAt()
        );
    }
}

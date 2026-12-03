package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.platform.GenerateInvoiceRequest;
import me.nilushan.timetables_be.dto.platform.InvoiceResponse;
import me.nilushan.timetables_be.dto.platform.MarkInvoicePaidRequest;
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
import me.nilushan.timetables_be.service.billing.ManualStubPaymentProvider;
import me.nilushan.timetables_be.service.billing.PaymentProvider;
import me.nilushan.timetables_be.service.impl.SubscriptionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SubscriptionBillingServiceTest {

    @Mock private SubscriptionPlanRepository planRepository;
    @Mock private SchoolSubscriptionRepository subscriptionRepository;
    @Mock private InvoiceRepository invoiceRepository;
    @Mock private SchoolRepository schoolRepository;
    @Mock private AuditLogService auditLogService;

    private final PaymentProvider paymentProvider = new ManualStubPaymentProvider();
    private SubscriptionServiceImpl subscriptionService;

    @BeforeEach
    void setUp() {
        subscriptionService = new SubscriptionServiceImpl(
                planRepository, subscriptionRepository, invoiceRepository,
                schoolRepository, paymentProvider, auditLogService
        );
    }

    @Test
    void assertGenerationAllowed_throwsWhenExpiredOrCancelled() {
        when(schoolRepository.findById(1L)).thenReturn(Optional.of(School.builder().id(1L).name("School 1").active(true).build()));
        when(schoolRepository.findById(2L)).thenReturn(Optional.of(School.builder().id(2L).name("School 2").active(true).build()));
        when(subscriptionRepository.findFirstBySchoolIdOrderByExpiresAtDesc(1L))
                .thenReturn(Optional.of(SchoolSubscription.builder()
                        .id(1L).schoolId(1L).planId(2L)
                        .status(SubscriptionStatus.ACTIVE)
                        .startsAt(OffsetDateTime.now().minusMonths(2))
                        .expiresAt(OffsetDateTime.now().minusDays(1))
                        .build()));

        assertThatThrownBy(() -> subscriptionService.assertGenerationAllowed(1L))
                .isInstanceOf(SubscriptionExpiredException.class)
                .hasMessageContaining("expired");

        when(subscriptionRepository.findFirstBySchoolIdOrderByExpiresAtDesc(2L))
                .thenReturn(Optional.of(SchoolSubscription.builder()
                        .id(2L).schoolId(2L).planId(2L)
                        .status(SubscriptionStatus.CANCELLED)
                        .startsAt(OffsetDateTime.now().minusDays(10))
                        .expiresAt(OffsetDateTime.now().plusDays(20))
                        .build()));

        assertThatThrownBy(() -> subscriptionService.assertGenerationAllowed(2L))
                .isInstanceOf(SubscriptionExpiredException.class);
    }

    @Test
    void generateInvoiceAndMarkPaid_extendsSubscriptionAndAllowsGeneration() {
        School school = School.builder().id(5L).name("Colombo Central").active(true).build();
        SubscriptionPlan standard = SubscriptionPlan.builder()
                .id(2L).code("STANDARD").name("Standard School Plan")
                .priceLkr(new BigDecimal("15000.00")).billingCycle(BillingCycle.MONTHLY).build();
        SchoolSubscription expiredSub = SchoolSubscription.builder()
                .id(12L).schoolId(5L).planId(2L)
                .status(SubscriptionStatus.EXPIRED)
                .startsAt(OffsetDateTime.now().minusDays(40))
                .expiresAt(OffsetDateTime.now().minusDays(10))
                .build();

        when(schoolRepository.findById(5L)).thenReturn(Optional.of(school));
        when(subscriptionRepository.findFirstBySchoolIdOrderByExpiresAtDesc(5L)).thenReturn(Optional.of(expiredSub));
        when(planRepository.findById(2L)).thenReturn(Optional.of(standard));
        when(invoiceRepository.save(any())).thenAnswer(inv -> {
            Invoice i = inv.getArgument(0);
            if (i.getId() == null) i.setId(88L);
            return i;
        });

        InvoiceResponse generated = subscriptionService.generateInvoice(
                5L,
                new GenerateInvoiceRequest(
                        LocalDate.now(),
                        LocalDate.now().plusMonths(1),
                        null, null, null, "Term 1 renewal"
                )
        );

        assertThat(generated.status()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(generated.amountLkr()).isEqualByComparingTo("15000.00");
        assertThat(generated.provider()).isEqualTo("MANUAL_STUB");

        Invoice storedInvoice = Invoice.builder()
                .id(88L).schoolId(5L).subscriptionId(12L).invoiceNo(generated.invoiceNo())
                .periodStart(generated.periodStart()).periodEnd(generated.periodEnd())
                .amountLkr(generated.amountLkr()).status(InvoiceStatus.PENDING)
                .provider("MANUAL_STUB").dueDate(generated.dueDate()).build();

        when(invoiceRepository.findById(88L)).thenReturn(Optional.of(storedInvoice));

        InvoiceResponse paid = subscriptionService.markInvoicePaid(
                88L,
                new MarkInvoicePaidRequest("BANK-SLIP-2026-009", 1, "Verified bank transfer")
        );

        assertThat(paid.status()).isEqualTo(InvoiceStatus.PAID);
        assertThat(paid.providerReference()).isEqualTo("BANK-SLIP-2026-009");
        assertThat(expiredSub.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(expiredSub.getExpiresAt()).isAfter(OffsetDateTime.now().plusDays(25));

        subscriptionService.assertGenerationAllowed(5L);
        verify(auditLogService).logCurrent(eq("INVOICE_MARKED_PAID"), eq("invoice"), eq(88L), any());
    }
}

package me.nilushan.timetables_be.service.billing;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Payment gateway abstraction for multi-school billing.
 * Phase 3 defaults to a manual offline stub until a live gateway (e.g. PayHere/Stripe) is plugged in.
 */
public interface PaymentProvider {

    String getProviderCode();

    String createChargeIntent(Long schoolId, String invoiceNo, BigDecimal amountLkr, LocalDate dueDate);

    String confirmManualSettlement(String invoiceNo, String externalReference);
}

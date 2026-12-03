package me.nilushan.timetables_be.service.billing;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Component
public class ManualStubPaymentProvider implements PaymentProvider {

    @Override
    public String getProviderCode() {
        return "MANUAL_STUB";
    }

    @Override
    public String createChargeIntent(Long schoolId, String invoiceNo, BigDecimal amountLkr, LocalDate dueDate) {
        return "STUB-INTENT-" + schoolId + "-" + invoiceNo;
    }

    @Override
    public String confirmManualSettlement(String invoiceNo, String externalReference) {
        if (externalReference != null && !externalReference.isBlank()) {
            return externalReference.trim();
        }
        return "MANUAL-PAID-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }
}

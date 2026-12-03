package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.platform.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface SubscriptionService {
    List<SubscriptionPlanResponse> listPlans();
    SchoolSubscriptionResponse getSchoolSubscription(Long schoolId);
    SchoolSubscriptionResponse assignSubscription(Long schoolId, AssignSubscriptionRequest request);
    void assertGenerationAllowed(Long schoolId);
    InvoiceResponse generateInvoice(Long schoolId, GenerateInvoiceRequest request);
    Page<InvoiceResponse> listInvoices(Long schoolId, Pageable pageable);
    InvoiceResponse markInvoicePaid(Long invoiceId, MarkInvoicePaidRequest request);
}

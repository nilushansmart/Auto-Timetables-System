package me.nilushan.timetables_be.dto.platform;

import me.nilushan.timetables_be.model.enums.BillingCycle;

import java.math.BigDecimal;

public record SubscriptionPlanResponse(
        Long id,
        String code,
        String name,
        String description,
        BigDecimal priceLkr,
        BillingCycle billingCycle,
        Integer maxTeachers,
        Integer maxClasses,
        Boolean active
) {}

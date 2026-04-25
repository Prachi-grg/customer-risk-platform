package com.riskengine.domain;

import com.riskengine.api.exception.RiskStateTransitionException;

import java.util.Map;
import java.util.Set;

public final class CustomerStateMachine {

    private static final Map<CustomerStatus, Set<CustomerStatus>> ALLOWED_TRANSITIONS = Map.of(
        CustomerStatus.ONBOARDING,   Set.of(CustomerStatus.ACTIVE),
        CustomerStatus.ACTIVE,       Set.of(CustomerStatus.UNDER_REVIEW, CustomerStatus.SUSPENDED),
        CustomerStatus.UNDER_REVIEW, Set.of(CustomerStatus.ACTIVE, CustomerStatus.SUSPENDED),
        CustomerStatus.SUSPENDED,    Set.of(CustomerStatus.CLOSED),
        CustomerStatus.CLOSED,       Set.of()
    );

    private CustomerStateMachine() {}

    public static void validateTransition(CustomerStatus from, CustomerStatus to) {
        Set<CustomerStatus> allowed = ALLOWED_TRANSITIONS.getOrDefault(from, Set.of());
        if (!allowed.contains(to)) {
            throw new RiskStateTransitionException(
                String.format("Transition from %s to %s is not permitted", from, to)
            );
        }
    }

    public static boolean canTransition(CustomerStatus from, CustomerStatus to) {
        return ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }
}

package com.riskengine.unit;

import com.riskengine.api.exception.RiskStateTransitionException;
import com.riskengine.domain.CustomerStateMachine;
import com.riskengine.domain.CustomerStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CustomerStateMachineTest {

    @ParameterizedTest(name = "{0} → {1} is valid")
    @CsvSource({
        "ONBOARDING, ACTIVE",
        "ACTIVE, UNDER_REVIEW",
        "ACTIVE, SUSPENDED",
        "UNDER_REVIEW, ACTIVE",
        "UNDER_REVIEW, SUSPENDED",
        "SUSPENDED, CLOSED"
    })
    void validTransitions(CustomerStatus from, CustomerStatus to) {
        assertThat(CustomerStateMachine.canTransition(from, to)).isTrue();
    }

    @ParameterizedTest(name = "{0} → {1} is invalid")
    @CsvSource({
        "ONBOARDING, UNDER_REVIEW",
        "ONBOARDING, SUSPENDED",
        "ONBOARDING, CLOSED",
        "ACTIVE, CLOSED",
        "ACTIVE, ONBOARDING",
        "SUSPENDED, ACTIVE",
        "SUSPENDED, UNDER_REVIEW",
        "CLOSED, ACTIVE"
    })
    void invalidTransitions(CustomerStatus from, CustomerStatus to) {
        assertThat(CustomerStateMachine.canTransition(from, to)).isFalse();
    }

    @Test
    void validateTransition_throwsOnInvalid() {
        assertThatThrownBy(() ->
            CustomerStateMachine.validateTransition(CustomerStatus.ONBOARDING, CustomerStatus.SUSPENDED)
        )
            .isInstanceOf(RiskStateTransitionException.class)
            .hasMessageContaining("ONBOARDING")
            .hasMessageContaining("SUSPENDED");
    }

    @Test
    void validateTransition_passesOnValid() {
        // Should not throw
        CustomerStateMachine.validateTransition(CustomerStatus.ONBOARDING, CustomerStatus.ACTIVE);
        CustomerStateMachine.validateTransition(CustomerStatus.ACTIVE, CustomerStatus.UNDER_REVIEW);
    }
}

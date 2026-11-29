package com.resolum.alivia.subscriptions;

import com.resolum.alivia.iam.interfaces.acl.IamContextFacade;
import com.resolum.alivia.profiles.domain.model.aggregates.Household;
import com.resolum.alivia.profiles.domain.model.queries.GetActiveHouseholdByUserIdQuery;
import com.resolum.alivia.profiles.domain.services.HouseholdQueryService;
import com.resolum.alivia.subscriptions.application.internal.eventhandlers.DemoSubscriptionInitializer;
import com.resolum.alivia.subscriptions.domain.model.aggregates.Plan;
import com.resolum.alivia.subscriptions.domain.model.aggregates.Subscription;
import com.resolum.alivia.subscriptions.domain.model.valueobjects.Money;
import com.resolum.alivia.subscriptions.domain.model.valueobjects.PlanStatus;
import com.resolum.alivia.subscriptions.infrastructure.persistence.jpa.repositories.PlanRepository;
import com.resolum.alivia.subscriptions.infrastructure.persistence.jpa.repositories.SubscriptionRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DemoSubscriptionInitializerTest {

    private final IamContextFacade iamContextFacade = mock(IamContextFacade.class);
    private final HouseholdQueryService householdQueryService = mock(HouseholdQueryService.class);
    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final SubscriptionRepository subscriptionRepository = mock(SubscriptionRepository.class);
    private final DemoSubscriptionInitializer initializer = new DemoSubscriptionInitializer(
            iamContextFacade, householdQueryService, planRepository, subscriptionRepository, "familia@alivia.com");

    @Test
    void createsActiveSubscriptionForTheAccountHousehold() {
        var household = mock(Household.class);
        when(household.getId()).thenReturn(10L);
        var plan = mock(Plan.class);
        when(plan.monthlyPriceFor(any())).thenReturn(new Money(new BigDecimal("99.00"), "PEN"));
        when(iamContextFacade.findUserIdByEmail("familia@alivia.com")).thenReturn(Optional.of(3L));
        when(subscriptionRepository.findFirstByUserIdOrderByIdDesc(3L)).thenReturn(Optional.empty());
        when(householdQueryService.handle(any(GetActiveHouseholdByUserIdQuery.class))).thenReturn(Optional.of(household));
        when(planRepository.findByStatusOrderByIdAsc(PlanStatus.ACTIVE)).thenReturn(List.of(plan));

        initializer.initialize();

        var captor = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).save(captor.capture());
        var subscription = captor.getValue();
        assertTrue(subscription.isCurrent());
        assertEquals("10", subscription.getHouseholdId());
    }

    @Test
    void skipsWhenTheAccountAlreadyHasASubscription() {
        when(iamContextFacade.findUserIdByEmail("familia@alivia.com")).thenReturn(Optional.of(3L));
        when(subscriptionRepository.findFirstByUserIdOrderByIdDesc(3L)).thenReturn(Optional.of(mock(Subscription.class)));

        initializer.initialize();

        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void skipsWhenNoActivePlanExists() {
        var household = mock(Household.class);
        when(household.getId()).thenReturn(10L);
        when(iamContextFacade.findUserIdByEmail("familia@alivia.com")).thenReturn(Optional.of(3L));
        when(subscriptionRepository.findFirstByUserIdOrderByIdDesc(3L)).thenReturn(Optional.empty());
        when(householdQueryService.handle(any(GetActiveHouseholdByUserIdQuery.class))).thenReturn(Optional.of(household));
        when(planRepository.findByStatusOrderByIdAsc(PlanStatus.ACTIVE)).thenReturn(List.of());

        initializer.initialize();

        verify(subscriptionRepository, never()).save(any());
    }
}

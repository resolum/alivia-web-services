package com.resolum.alivia.subscriptions.application.internal.eventhandlers;

import com.resolum.alivia.iam.interfaces.acl.IamContextFacade;
import com.resolum.alivia.profiles.domain.model.aggregates.Household;
import com.resolum.alivia.profiles.domain.model.queries.GetActiveHouseholdByUserIdQuery;
import com.resolum.alivia.profiles.domain.services.HouseholdQueryService;
import com.resolum.alivia.subscriptions.domain.model.aggregates.Subscription;
import com.resolum.alivia.subscriptions.domain.model.valueobjects.*;
import com.resolum.alivia.subscriptions.infrastructure.persistence.jpa.repositories.PlanRepository;
import com.resolum.alivia.subscriptions.infrastructure.persistence.jpa.repositories.SubscriptionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Gives the demo family/caregiver account an active subscription for its household on local startup, so
 * GET /subscriptions/current answers without going through Stripe checkout. Billing ids are fake.
 * shortcut: reads the household through the Profiles query service directly (dev-only seed).
 */
@Slf4j
@Component
@Profile("dev")
public class DemoSubscriptionInitializer {

    private final IamContextFacade iamContextFacade;
    private final HouseholdQueryService householdQueryService;
    private final PlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final String email;

    public DemoSubscriptionInitializer(IamContextFacade iamContextFacade,
                                       HouseholdQueryService householdQueryService,
                                       PlanRepository planRepository,
                                       SubscriptionRepository subscriptionRepository,
                                       @Value("${alivia.iam.demo-caregiver.email:familia@alivia.com}") String email) {
        this.iamContextFacade = iamContextFacade;
        this.householdQueryService = householdQueryService;
        this.planRepository = planRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.email = email;
    }

    // After the plan catalog (@Order(0)) and the demo household (@Order(2)).
    @Order(3)
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void initialize() {
        var userId = iamContextFacade.findUserIdByEmail(email).orElse(null);
        if (userId == null || subscriptionRepository.findFirstByUserIdOrderByIdDesc(userId).isPresent()) {
            return;
        }
        var householdId = householdQueryService.handle(new GetActiveHouseholdByUserIdQuery(
                        new com.resolum.alivia.shared.domain.model.valueobjects.UserId(userId)))
                .map(Household::getId).orElse(null);
        var plan = planRepository.findByStatusOrderByIdAsc(PlanStatus.ACTIVE).stream().findFirst().orElse(null);
        if (householdId == null || plan == null) {
            log.warn("Demo subscription not seeded: household or active plan missing");
            return;
        }
        var selection = new ActuatorSelection(List.of(new ActuatorQuantity(ActuatorType.DOOR, 1)));
        var subscription = new Subscription(new UserId(userId), new HouseholdId(String.valueOf(householdId)), plan,
                selection, plan.monthlyPriceFor(selection), "cus_demo_" + userId, UUID.randomUUID().toString());
        subscription.linkStripeSubscription("sub_demo_" + userId);
        var now = LocalDateTime.now();
        subscription.activate(new BillingPeriod(now, now.plusMonths(1)));
        subscriptionRepository.save(subscription);
        log.info("Seeded demo subscription {} for household {}", subscription.getId(), householdId);
    }
}
